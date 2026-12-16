package com.fabiankevin.app.services;

import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.models.enums.household.AccessLevel;
import com.fabiankevin.app.models.enums.household.HouseholdMemberStatus;
import com.fabiankevin.app.models.enums.household.InvitationStatus;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.models.household.HouseholdMember;
import com.fabiankevin.app.models.household.HouseholdSummary;
import com.fabiankevin.app.models.household.Invitation;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.persistence.InvitationRepository;
import com.fabiankevin.app.services.commands.household.invitations.AcceptInvitationCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DefaultInvitationServiceCacheTest {

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private HouseholdService householdService;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private HouseholdRepository householdRepository;

    @MockitoBean
    private InvitationRepository invitationRepository;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private EntitlementService entitlementService;

    @MockitoBean(name = "invitationEventPublisher")
    private EventPublisher invitationEventPublisher;

    @MockitoBean(name = "householdEventPublisher")
    private EventPublisher householdEventPublisher;

    @BeforeEach
    void clearCache() {
        Optional.ofNullable(cacheManager.getCache("households"))
                .ifPresent(Cache::clear);
    }

    private Household buildHousehold(UUID id, String name, UUID leaderId, List<HouseholdMember> members) {
        return Household.builder()
                .id(id)
                .name(name)
                .leaderId(leaderId)
                .members(members)
                .active(true)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    private HouseholdMember buildMember(UUID userId) {
        return HouseholdMember.builder()
                .id(userId)
                .userId(userId)
                .accessLevel(AccessLevel.VIEW_ONLY)
                .status(HouseholdMemberStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build();
    }

    private Invitation buildInvitation(UUID id, UUID inviterId, UUID inviteeId, UUID householdId) {
        return Invitation.builder()
                .id(id)
                .inviterUserId(inviterId)
                .inviteeUserId(inviteeId)
                .proposedRole(AccessLevel.VIEW_ONLY)
                .status(InvitationStatus.PENDING)
                .createdAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(604800))
                .householdId(householdId)
                .build();
    }

    @Nested
    class AcceptInvitationCacheEviction {

        @Test
        void givenAcceptInvitation_thenCacheIsEvicted() {
            UUID inviterId = UUID.randomUUID();
            UUID inviteeId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();
            UUID invitationId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Family Budget", inviterId,
                    new ArrayList<>(List.of(buildMember(inviterId))));
            Invitation invitation = buildInvitation(invitationId, inviterId, inviteeId, householdId);

            when(householdRepository.retrieveByUserId(inviteeId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(inviteeId);

            when(invitationRepository.findById(invitationId)).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(householdRepository.findById(householdId)).thenReturn(Optional.of(household));
            when(householdRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AcceptInvitationCommand command = new AcceptInvitationCommand(invitationId, inviteeId);
            invitationService.acceptInvitation(command);

            when(householdRepository.retrieveByUserId(inviteeId)).thenReturn(List.of(
                    buildHousehold(householdId, "Family Budget", inviterId,
                            new ArrayList<>(List.of(buildMember(inviterId), buildMember(inviteeId))))));

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(inviteeId);

            assertEquals(2, afterEviction.getFirst().members().size());
            verify(householdRepository, times(2)).retrieveByUserId(inviteeId);
        }

        @Test
        void givenAcceptInvitation_thenOtherUsersCacheIsAlsoEvicted() {
            UUID inviterId = UUID.randomUUID();
            UUID inviteeId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();
            UUID invitationId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Family Budget", inviterId,
                    new ArrayList<>(List.of(buildMember(inviterId))));
            Invitation invitation = buildInvitation(invitationId, inviterId, inviteeId, householdId);

            when(householdRepository.retrieveByUserId(inviterId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(inviterId);

            when(invitationRepository.findById(invitationId)).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(householdRepository.findById(householdId)).thenReturn(Optional.of(household));
            when(householdRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AcceptInvitationCommand command = new AcceptInvitationCommand(invitationId, inviteeId);
            invitationService.acceptInvitation(command);

            when(householdRepository.retrieveByUserId(inviterId)).thenReturn(List.of(
                    buildHousehold(householdId, "Family Budget", inviterId,
                            new ArrayList<>(List.of(buildMember(inviterId), buildMember(inviteeId))))));

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(inviterId);

            assertEquals(2, afterEviction.getFirst().members().size());
            verify(householdRepository, times(2)).retrieveByUserId(inviterId);
        }
    }
}