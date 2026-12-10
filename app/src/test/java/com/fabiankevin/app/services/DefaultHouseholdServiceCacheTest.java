package com.fabiankevin.app.services;

import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.household.AccessLevel;
import com.fabiankevin.app.models.enums.household.HouseholdMemberStatus;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.models.household.HouseholdMember;
import com.fabiankevin.app.models.household.HouseholdSummary;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.persistence.InvitationRepository;
import com.fabiankevin.app.services.commands.household.OrganizeHouseholdCommand;
import com.fabiankevin.app.services.commands.household.PatchHouseholdCommand;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DefaultHouseholdServiceCacheTest {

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

    @MockitoBean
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

    @Nested
    class RetrieveByUserIdCaching {

        @Test
        void givenFirstCall_thenResultIsCachedAndRepositoryIsCalledOnce() {
            UUID userId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();
            Household household = buildHousehold(householdId, "Family Budget", userId,
                    new ArrayList<>(List.of(buildMember(userId))));

            when(householdRepository.retrieveByUserId(userId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(
                    List.of(User.builder().id(userId).firstName("Test").lastName("User").build()));

            List<HouseholdSummary> firstResult = householdService.retrieveByUserId(userId);
            List<HouseholdSummary> secondResult = householdService.retrieveByUserId(userId);

            assertNotNull(firstResult);
            assertFalse(firstResult.isEmpty());
            assertEquals(firstResult, secondResult);
            verify(householdRepository, times(1)).retrieveByUserId(userId);
        }

        @Test
        void givenCachedResult_thenDifferentUserIdDoesNotUseCache() {
            UUID userA = UUID.randomUUID();
            UUID userB = UUID.randomUUID();

            Household householdA = buildHousehold(UUID.randomUUID(), "Household A", userA,
                    new ArrayList<>(List.of(buildMember(userA))));
            Household householdB = buildHousehold(UUID.randomUUID(), "Household B", userB,
                    new ArrayList<>(List.of(buildMember(userB))));

            when(householdRepository.retrieveByUserId(userA)).thenReturn(List.of(householdA));
            when(householdRepository.retrieveByUserId(userB)).thenReturn(List.of(householdB));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            List<HouseholdSummary> resultA = householdService.retrieveByUserId(userA);
            List<HouseholdSummary> resultB = householdService.retrieveByUserId(userB);

            assertEquals("Household A", resultA.getFirst().name());
            assertEquals("Household B", resultB.getFirst().name());
            verify(householdRepository, times(1)).retrieveByUserId(userA);
            verify(householdRepository, times(1)).retrieveByUserId(userB);
        }
    }

    @Nested
    class RemoveMemberCacheEviction {

        @Test
        void givenRemoveMember_thenCacheIsEvictedForRequestingUser() {
            UUID leaderId = UUID.randomUUID();
            UUID participantId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Family Budget", leaderId,
                    new ArrayList<>(List.of(buildMember(leaderId), buildMember(participantId))));

            when(householdRepository.findById(householdId)).thenReturn(Optional.of(household));
            when(householdRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(leaderId);

            householdService.removeMember(householdId, participantId, leaderId);

            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(
                    buildHousehold(householdId, "Family Budget", leaderId,
                            new ArrayList<>(List.of(buildMember(leaderId))))));

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(leaderId);

            assertEquals(1, afterEviction.getFirst().members().size());
            verify(householdRepository, times(2)).retrieveByUserId(leaderId);
        }
    }

    @Nested
    class PatchHouseholdCacheEviction {

        @Test
        void givenPatchHousehold_thenCacheIsEvicted() {
            UUID leaderId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Old Name", leaderId,
                    new ArrayList<>(List.of(buildMember(leaderId))));

            when(householdRepository.findById(householdId)).thenReturn(Optional.of(household));
            when(householdRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(leaderId);

            PatchHouseholdCommand command = PatchHouseholdCommand.builder()
                    .id(householdId)
                    .householdName("New Name")
                    .playerId(leaderId)
                    .build();

            householdService.patchHousehold(command);

            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(
                    buildHousehold(householdId, "New Name", leaderId,
                            new ArrayList<>(List.of(buildMember(leaderId))))));

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(leaderId);

            assertEquals("New Name", afterEviction.getFirst().name());
            verify(householdRepository, times(2)).retrieveByUserId(leaderId);
        }
    }

    @Nested
    class OrganizeCacheEviction {

        @Test
        void givenOrganizeHousehold_thenCacheIsEvicted() {
            UUID leaderId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Existing Household", leaderId,
                    new ArrayList<>(List.of(buildMember(leaderId))));

            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(leaderId);

            when(householdRepository.findByUserId(leaderId)).thenReturn(Optional.empty());
            when(householdRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            OrganizeHouseholdCommand command = new OrganizeHouseholdCommand(leaderId, "New Household");
            householdService.organize(command);

            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(
                    buildHousehold(householdId, "New Household", leaderId,
                            new ArrayList<>(List.of(buildMember(leaderId))))));

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(leaderId);

            assertEquals("New Household", afterEviction.getFirst().name());
            verify(householdRepository, times(2)).retrieveByUserId(leaderId);
        }
    }

    @Nested
    class DisbandHouseholdCacheEviction {

        @Test
        void givenDisbandHousehold_thenCacheIsEvicted() {
            UUID leaderId = UUID.randomUUID();
            UUID householdId = UUID.randomUUID();

            Household household = buildHousehold(householdId, "Family Budget", leaderId,
                    new ArrayList<>(List.of(buildMember(leaderId))));

            when(householdRepository.findById(householdId)).thenReturn(Optional.of(household));
            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of(household));
            when(userClient.getUsersByIds(any())).thenReturn(List.of());

            householdService.retrieveByUserId(leaderId);

            householdService.disbandHousehold(householdId, leaderId);

            when(householdRepository.retrieveByUserId(leaderId)).thenReturn(List.of());

            List<HouseholdSummary> afterEviction = householdService.retrieveByUserId(leaderId);

            assertTrue(afterEviction.isEmpty());
            verify(householdRepository, times(2)).retrieveByUserId(leaderId);
        }
    }
}