package com.fabiankevin.app.web.controllers;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.models.AccountType;
import com.fabiankevin.app.accounts.domain.services.AccountService;
import com.fabiankevin.app.accounts.domain.services.commands.CreateAccountCommand;
import com.fabiankevin.app.accounts.persistence.entities.AccountEntity;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.services.CategoryService;
import com.fabiankevin.app.categories.persistence.entities.CategoryEntity;
import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EntityType;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import com.fabiankevin.app.persistence.RecurringTransactionRepository;
import com.fabiankevin.app.persistence.entities.TransactionEntity;
import com.fabiankevin.app.persistence.jpa_repositories.JpaRecurringTransactionRepository;
import com.fabiankevin.app.persistence.jpa_repositories.JpaTransactionRepository;
import com.fabiankevin.app.services.EntitlementService;
import com.fabiankevin.app.services.RecurringTransactionService;
import com.fabiankevin.app.services.commands.CreateCategoryCommand;
import com.fabiankevin.app.sync_devices.domain.models.SyncChange;
import com.fabiankevin.app.sync_devices.domain.models.SyncChangeOperationType;
import com.fabiankevin.app.sync_devices.persistence.JpaSyncChangeRepository;
import com.fabiankevin.app.sync_devices.persistence.entities.SyncChangeEntity;
import com.fabiankevin.app.web.controllers.dtos.CreateRecurringTransactionRequest;
import com.fabiankevin.app.web.controllers.dtos.PatchRecurringTransactionRequest;
import com.fabiankevin.app.web.controllers.dtos.household.HouseholdResponse;
import com.fabiankevin.app.web.controllers.helper.HouseholdServiceTestHelper;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RecurringTransactionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @MockitoBean
    private OAuth2AuthorizedClientRepository oAuth2AuthorizedClientRepository;

    @MockitoBean
    private UserClient userClient;

    @Autowired
    @Qualifier("syncChangeAwareRecurringTransactionService")
    private RecurringTransactionService recurringTransactionService;

    @MockitoSpyBean
    private RecurringTransactionRepository recurringTransactionRepository;

    @Autowired
    private JpaRecurringTransactionRepository jpaRecurringTransactionRepository;

    @Autowired
    @Qualifier("defaultCategoryService")
    private CategoryService categoryService;

    @Autowired
    @Qualifier("defaultAccountService")
    private AccountService accountService;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private HouseholdServiceTestHelper householdHelper;

    @MockitoBean
    private EntitlementService entitlementService;

    @Autowired
    private JpaSyncChangeRepository jpaSyncChangeRepository;

    @Nested
    class CreateRecurringTransaction {

        @Test
        void givenValidRequest_thenReturnsCreatedWithSummary() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            LocalDate today = LocalDate.now();
            LocalDate expectedNextOccurrenceDate = today.getDayOfMonth() < request.dayOfMonth()
                    ? today.withDayOfMonth(request.dayOfMonth())
                    : today.plusMonths(1).withDayOfMonth(request.dayOfMonth());
            int expectedRemainingDays = (int) ChronoUnit.DAYS.between(today, expectedNextOccurrenceDate);

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.description").value("Monthly subscription"))
                    .andExpect(jsonPath("$.amount").value(15.99))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("GROCERIES"))
                    .andExpect(jsonPath("$.category.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.category.icon").value("local_grocery_store"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.name").value("Cash Wallet"))
                    .andExpect(jsonPath("$.account.currency").value("USD"))
                    .andExpect(jsonPath("$.dayOfMonth").value(15))
                    .andExpect(jsonPath("$.remainingDays").value(expectedRemainingDays))
                    .andExpect(jsonPath("$.transactionStatus").value("UPCOMING"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"));
        }

        @Test
        void givenValidCreateRecurringTransactionRequest_thenShouldCreateSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            String responseBody = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();

            UUID recurringTransactionId = UUID.fromString(jsonMapper.readTree(responseBody).get("id").asText());

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.RECURRING_TRANSACTIONS)
                    .filter(change -> change.getEntityId().equals(recurringTransactionId))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.CREATE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            assertThat(syncChange.userId()).isEqualTo(userId);
            assertThat(syncChange.entityType()).isEqualTo(EntityType.RECURRING_TRANSACTIONS);
            assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.CREATE);
            assertThat(syncChange.payload()).isNotEmpty();
            assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenNoEndDateFlag_thenReturnsCreatedWithEndDateNull() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(true)
                    .dayOfMonth(0)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.endDate").isEmpty())
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }

        @Test
        void givenVariableAmountFlag_thenReturnsCreatedWithAmountZero() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(0)
                    .variableAmount(true)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.amount").value(0.0))
                    .andExpect(jsonPath("$.variableAmount").value(true))
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }

        @Test
        void givenNoJwt_thenReturnsForbidden() throws Exception {
            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(UUID.randomUUID())
                    .accountId(UUID.randomUUID())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNonExistentAccount_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(UUID.randomUUID())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenNonExistentCategory_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(UUID.randomUUID())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenDayOfMonthOutOfRange_thenReturnsBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(50)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void givenVariableAmountFlagWithNonZeroAmount_thenReturnsBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(true)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void givenRequestWithExplicitId_thenUsesProvidedId() throws Exception {
            UUID userId = UUID.randomUUID();
            UUID explicitId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .id(explicitId)
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(explicitId.toString()))
                    .andExpect(jsonPath("$.description").value("Monthly subscription"));
        }
    }

    @Nested
    class GetRecurringTransactions {

        @Autowired
        private JpaTransactionRepository jpaTransactionRepository;

        @BeforeEach
        void beforeEach() {
            jpaTransactionRepository.deleteAll();
            jpaRecurringTransactionRepository.deleteAll();
        }

        @Test
        void givenRecurringTransactionsExist_thenReturnsListOfSummaries() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated());

            mockMvc.perform(get("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].id").isNotEmpty())
                    .andExpect(jsonPath("$[0].description").value("Monthly subscription"))
                    .andExpect(jsonPath("$[0].amount").value(15.99))
                    .andExpect(jsonPath("$[0].variableAmount").value(false))
                    .andExpect(jsonPath("$[0].category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$[0].category.name").value("GROCERIES"))
                    .andExpect(jsonPath("$[0].category.type").value("EXPENSE"))
                    .andExpect(jsonPath("$[0].category.icon").value("local_grocery_store"))
                    .andExpect(jsonPath("$[0].category.active").value(true))
                    .andExpect(jsonPath("$[0].category.system").value(false))
                    .andExpect(jsonPath("$[0].category.createdAt").exists())
                    .andExpect(jsonPath("$[0].category.updatedAt").exists())
                    .andExpect(jsonPath("$[0].account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$[0].account.name").value("Cash Wallet"))
                    .andExpect(jsonPath("$[0].account.currency").value("USD"))
                    .andExpect(jsonPath("$[0].account.type").exists())
                    .andExpect(jsonPath("$[0].account.active").value(true))
                    .andExpect(jsonPath("$[0].account.createdAt").exists())
                    .andExpect(jsonPath("$[0].account.updatedAt").exists())
                    .andExpect(jsonPath("$[0].account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$[0].account.user.firstName").value("John"))
                    .andExpect(jsonPath("$[0].account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$[0].account.user.initial").value("JD"))
                    .andExpect(jsonPath("$[0].dayOfMonth").value(15))
                    .andExpect(jsonPath("$[0].nextOccurrenceDate").exists())
                    .andExpect(jsonPath("$[0].endDate").exists())
                    .andExpect(jsonPath("$[0].remainingDays").isNumber())
                    .andExpect(jsonPath("$[0].remainingDays").value(Matchers.greaterThan(0)))
                    .andExpect(jsonPath("$[0].transactionStatus").value("UPCOMING"))
                    .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$[0].updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$[0].updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$[0].updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$[0].updatedBy.initial").value("JD"))
                    .andExpect(jsonPath("$[0].createdAt").exists())
                    .andExpect(jsonPath("$[0].updatedAt").exists());
        }

        @Test
        void givenUserWithPartyMembers_thenReturnsConsolidatedRecurringTransactions() throws Exception {
            UUID partyLeaderId = UUID.randomUUID();
            UUID inviteeId = UUID.randomUUID();

            // Set up user mocks before party operations
            when(userClient.getUserByEmail("invitee@example.com"))
                    .thenReturn(User.builder().id(inviteeId).firstName("Bob").lastName("Jones").build());
            when(userClient.getUsersByIds(argThat(ids -> ids.contains(partyLeaderId) && ids.contains(inviteeId))))
                    .thenReturn(
                            List.of(
                                    User.builder().id(partyLeaderId).firstName("Alice").lastName("Smith").build(),
                                    User.builder().id(inviteeId).firstName("Bob").lastName("Jones").build()
                            )
                    );

            // Create party and invite + accept via helper
            HouseholdResponse householdResponse = householdHelper.createHouseHold(partyLeaderId);
            householdHelper.inviteAndAccept(householdResponse.id(), partyLeaderId, inviteeId, "invitee@example.com");

            // Create recurring transactions for both users
            Category leaderCategory = createCategory(partyLeaderId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account leaderAccount = createAccount(partyLeaderId, "Cash Wallet");

            CreateRecurringTransactionRequest leaderRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription - Alice")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(leaderCategory.id())
                    .accountId(leaderAccount.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", partyLeaderId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(leaderRequest)))
                    .andExpect(status().isCreated());

            Category inviteeCategory = createCategory(inviteeId, "TRANSPORT", TransactionType.EXPENSE, "bus");
            Account inviteeAccount = createAccount(inviteeId, "Bank Account");

            CreateRecurringTransactionRequest inviteeRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription - Bob")
                    .amount(25.00)
                    .variableAmount(false)
                    .categoryId(inviteeCategory.id())
                    .accountId(inviteeAccount.id())
                    .noEndDate(false)
                    .dayOfMonth(20)
                    .durationMonths(12)
                    .build();

            mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", inviteeId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(inviteeRequest)))
                    .andExpect(status().isCreated());

            mockMvc.perform(get("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", partyLeaderId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    // Both recurring transactions present — order may vary
                    .andExpect(jsonPath("$[*].description").value(
                            containsInAnyOrder("Monthly subscription - Alice", "Monthly subscription - Bob")
                    ))
                    .andExpect(jsonPath("$[*].category.id").isArray())
                    .andExpect(jsonPath("$[*].account.id").isArray())
                    .andExpect(jsonPath("$[*].account.user.id").value(
                            containsInAnyOrder(
                                    partyLeaderId.toString(),
                                    inviteeId.toString()
                            )
                    ))
                    .andExpect(jsonPath("$[*].account.user.firstName").value(
                            containsInAnyOrder("Alice", "Bob")
                    ))
                    .andExpect(jsonPath("$[*].account.user.lastName").value(
                            containsInAnyOrder("Smith", "Jones")
                    ))
                    .andExpect(jsonPath("$[*].account.user.initial").value(
                            containsInAnyOrder("AS", "BJ")
                    ));
        }

        @Test
        void givenRecurringTransactionAlreadyOccurred_thenStatusShouldBePaidThenIncoming() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");
            LocalDate today = LocalDate.now();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            RecurringTransaction recurringTransaction = RecurringTransaction.builder()
                    .updatedById(userId)
                    .addedById(userId)
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .category(category)
                    .account(account)
                    .dayOfMonth(today.getDayOfMonth())
                    .nextOccurrenceDate(today)
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);

            TransactionEntity linkedTransaction = TransactionEntity.builder()
                    .id(UUID.randomUUID())
                    .account(AccountEntity.from(account))
                    .category(CategoryEntity.from(category))
                    .amount(15.99)
                    .description("Monthly subscription")
                    .transactionDate(today)
                    .recurringTransactionId(saved.id())
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            jpaTransactionRepository.save(linkedTransaction);

            // Current month: nextOccurrenceDate <= today and a linked transaction exists → PAID
            mockMvc.perform(get("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].nextOccurrenceDate").value(today.toString()))
                    .andExpect(jsonPath("$[0].transactionStatus").value("PAID"));

            // Month changes: advance nextOccurrenceDate to next month (> today) → UPCOMING
            RecurringTransaction advanced = saved.toBuilder()
                    .nextOccurrenceDate(today.plusMonths(1))
                    .updatedAt(Instant.now())
                    .build();
            recurringTransactionRepository.update(advanced);

            mockMvc.perform(get("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].nextOccurrenceDate").value(today.plusMonths(1).toString()))
                    .andExpect(jsonPath("$[0].transactionStatus").value("UPCOMING"));
        }

        @Test
        void givenNoRecurringTransactions_thenReturnsEmptyList() throws Exception {
            UUID userId = UUID.randomUUID();

            mockMvc.perform(get("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }

    @Nested
    class DeleteRecurringTransaction {

        @Test
        void givenExistingRecurringTransaction_thenReturnsNoContent() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult result = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();

            mockMvc.perform(MockMvcRequestBuilders.delete("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isNoContent());
        }

        @Test
        void givenValidDeleteRecurringTransactionRequest_thenShouldCreateSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            CreateRecurringTransactionRequest request = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult result = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();

            mockMvc.perform(MockMvcRequestBuilders.delete("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isNoContent());

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.RECURRING_TRANSACTIONS)
                    .filter(change -> change.getEntityId().equals(UUID.fromString(id)))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.DELETE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            assertThat(syncChange.userId()).isEqualTo(userId);
            assertThat(syncChange.entityType()).isEqualTo(EntityType.RECURRING_TRANSACTIONS);
            assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.DELETE);
            assertThat(syncChange.payload()).isNotEmpty();
            assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenNonExistentRecurringTransaction_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            mockMvc.perform(MockMvcRequestBuilders.delete("/api/recurring-transactions/{id}", UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenUserNotInAccountHousehold_thenReturnsForbidden() throws Exception {
            UUID partyLeaderId = UUID.randomUUID();
            UUID outsiderId = UUID.randomUUID();

            // Set up user mocks before party operations
            when(userClient.getUserByEmail("invitee@example.com"))
                    .thenReturn(User.builder().id(UUID.randomUUID()).firstName("Bob").lastName("Jones").build());
            when(userClient.getUsersByIds(argThat(ids -> ids.contains(partyLeaderId) && ids.contains(outsiderId))))
                    .thenReturn(
                            List.of(
                                    User.builder().id(partyLeaderId).firstName("Alice").lastName("Smith").build(),
                                    User.builder().id(outsiderId).firstName("Charlie").lastName("Brown").build()
                            )
                    );

            // Create household for partyLeaderId only (no one else is a member)
            householdHelper.createHouseHold(partyLeaderId);

            // Create a recurring transaction for the party leader
            Category leaderCategory = createCategory(partyLeaderId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account leaderAccount = createAccount(partyLeaderId, "Cash Wallet");

            CreateRecurringTransactionRequest leaderRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription - Alice")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(leaderCategory.id())
                    .accountId(leaderAccount.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(partyLeaderId)))
                    .thenReturn(List.of(User.builder().id(partyLeaderId).firstName("Alice").lastName("Smith").build()));

            MvcResult result = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", partyLeaderId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(leaderRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();

            // Outsider tries to delete the party leader's recurring transaction
            mockMvc.perform(MockMvcRequestBuilders.delete("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", outsiderId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class PatchRecurringTransaction {

        @Test
        void givenExistingRecurringTransaction_thenReturnsUpdatedSummary() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");
            Category newCategory = createCategory(userId, "ENTERTAINMENT", TransactionType.EXPENSE, "movie");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .description("Updated subscription")
                    .amount(25.99)
                    .categoryId(newCategory.id())
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.description").value("Updated subscription"))
                    .andExpect(jsonPath("$.amount").value(25.99))
                    .andExpect(jsonPath("$.category.id").value(newCategory.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("ENTERTAINMENT"))
                    .andExpect(jsonPath("$.category.type").exists())
                    .andExpect(jsonPath("$.category.icon").exists())
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.name").value("Cash Wallet"))
                    .andExpect(jsonPath("$.account.currency").value("USD"))
                    .andExpect(jsonPath("$.dayOfMonth").value(15))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"));
        }

        @Test
        void givenValidPatchRecurringTransactionRequest_thenShouldCreateSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .amount(25.99)
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk());

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.RECURRING_TRANSACTIONS)
                    .filter(change -> change.getEntityId().equals(UUID.fromString(id)))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.UPDATE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            assertThat(syncChange.userId()).isEqualTo(userId);
            assertThat(syncChange.entityType()).isEqualTo(EntityType.RECURRING_TRANSACTIONS);
            assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.UPDATE);
            assertThat(syncChange.payload()).isNotEmpty();
            assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenNonExistentRecurringTransaction_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .description("Updated subscription")
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenExistingRecurringTransactionWithEndDate_thenPatchNoEndDateReturnsEndDateNull() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.endDate").exists())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .noEndDate(true)
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.endDate").isEmpty())
                    .andExpect(jsonPath("$.description").value("Monthly subscription"))
                    .andExpect(jsonPath("$.amount").value(15.99))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.dayOfMonth").value(15))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"));
        }

        @Test
        void givenExistingRecurringTransactionWithNoEndDate_thenPatchNoEndDateFalseWithoutDurationMonthsReturnsBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(true)
                    .dayOfMonth(0)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.endDate").isEmpty())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .noEndDate(false)
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void givenExistingRecurringTransactionWithNonZeroAmount_thenPatchVariableAmountTrueWithoutAmountZero_thenReturnsBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .variableAmount(true)
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void givenExistingRecurringTransactionWithNoEndDate_thenPatchNoEndDateFalseWithDurationMonthsWithEndDateNotNull_thenReturnsOk() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(true)
                    .dayOfMonth(0)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.endDate").isEmpty())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .noEndDate(false)
                    .durationMonths(3)
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.endDate").exists())
                    .andExpect(jsonPath("$.endDate").isNotEmpty())
                    .andExpect(jsonPath("$.description").value("Monthly subscription"))
                    .andExpect(jsonPath("$.amount").value(15.99))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"));
        }

        @Test
        void givenExistingRecurringTransaction_thenPatchDayOfMonthOnly_thenReturnsUpdatedNextOccurrenceDate_thenReturnsOk() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();
            String originalNextOccurrenceDate = jsonMapper.readTree(createResult.getResponse().getContentAsString())
                    .get("nextOccurrenceDate").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .dayOfMonth(25)
                    .build();

            MvcResult patchResult = mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.dayOfMonth").value(25))
                    .andExpect(jsonPath("$.description").value("Monthly subscription"))
                    .andExpect(jsonPath("$.amount").value(15.99))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"))
                    .andReturn();

            String updatedNextOccurrenceDate = jsonMapper.readTree(patchResult.getResponse().getContentAsString())
                    .get("nextOccurrenceDate").asText();
            org.junit.jupiter.api.Assertions.assertNotEquals(originalNextOccurrenceDate, updatedNextOccurrenceDate);
        }

        @Test
        void givenExistingRecurringTransaction_thenPatchNonExistentCategory_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .categoryId(UUID.randomUUID())
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenExistingRecurringTransaction_thenPatchNonExistentAccount_thenReturnsNotFound() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .accountId(UUID.randomUUID())
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenExistingRecurringTransaction_thenPatchEmptyBody_thenReturnsUnchangedSummary_thenReturnsOk() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateRecurringTransactionRequest createRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(category.id())
                    .accountId(account.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            MvcResult createResult = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(createRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder().build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.description").value("Monthly subscription"))
                    .andExpect(jsonPath("$.amount").value(15.99))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("GROCERIES"))
                    .andExpect(jsonPath("$.category.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.name").value("Cash Wallet"))
                    .andExpect(jsonPath("$.account.currency").value("USD"))
                    .andExpect(jsonPath("$.dayOfMonth").value(15))
                    .andExpect(jsonPath("$.variableAmount").value(false))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.initial").value("JD"));
        }

        @Test
        void givenUserNotInAccountHousehold_thenReturnsForbidden() throws Exception {
            UUID partyLeaderId = UUID.randomUUID();
            UUID outsiderId = UUID.randomUUID();

            // Set up user mocks before party operations
            when(userClient.getUserByEmail("invitee@example.com"))
                    .thenReturn(User.builder().id(UUID.randomUUID()).firstName("Bob").lastName("Jones").build());
            when(userClient.getUsersByIds(argThat(ids -> ids.contains(partyLeaderId) && ids.contains(outsiderId))))
                    .thenReturn(
                            List.of(
                                    User.builder().id(partyLeaderId).firstName("Alice").lastName("Smith").build(),
                                    User.builder().id(outsiderId).firstName("Charlie").lastName("Brown").build()
                            )
                    );

            // Create household for partyLeaderId only (no one else is a member)
            householdHelper.createHouseHold(partyLeaderId);

            // Create a recurring transaction for the party leader
            Category leaderCategory = createCategory(partyLeaderId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account leaderAccount = createAccount(partyLeaderId, "Cash Wallet");

            CreateRecurringTransactionRequest leaderRequest = CreateRecurringTransactionRequest.builder()
                    .description("Monthly subscription - Alice")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(leaderCategory.id())
                    .accountId(leaderAccount.id())
                    .noEndDate(false)
                    .dayOfMonth(15)
                    .durationMonths(6)
                    .build();

            when(userClient.getUsersByIds(List.of(partyLeaderId)))
                    .thenReturn(List.of(User.builder().id(partyLeaderId).firstName("Alice").lastName("Smith").build()));

            MvcResult result = mockMvc.perform(post("/api/recurring-transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", partyLeaderId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(leaderRequest)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String id = jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();

            // Outsider tries to patch the party leader's recurring transaction
            PatchRecurringTransactionRequest patchRequest = PatchRecurringTransactionRequest.builder()
                    .description("Updated subscription - Charlie tries to edit")
                    .build();

            mockMvc.perform(MockMvcRequestBuilders.patch("/api/recurring-transactions/{id}", id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", outsiderId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class ProcessDueRecurringTransactions {
        @Autowired
        private JpaTransactionRepository jpaTransactionRepository;

        @BeforeEach
        void beforeEach() {
            jpaTransactionRepository.deleteAll();
        }

        @Test
        void givenValidClientCredentials_thenTriggerProcessDueReturnsAccepted() throws Exception {
            mockMvc.perform(post("/api/recurring-transactions/process-due")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("laan:operator"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", UUID.randomUUID())
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isAccepted());
        }

        @Test
        void givenNoJwt_thenReturnsForbidden() throws Exception {
            mockMvc.perform(post("/api/recurring-transactions/process-due"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenDueRecurringTransaction_thenProcessDueAdvancesNextOccurrenceDateToNextMonth() {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");
            LocalDate today = LocalDate.now().atStartOfDay().toLocalDate();
            int dayOfMonth = today.plusMonths(1).lengthOfMonth() >= 15 ? 15 : today.plusMonths(1).lengthOfMonth();
            LocalDate pastDate = today.minusDays(1);

            RecurringTransaction recurringTransaction = RecurringTransaction.builder()
                    .updatedById(userId)
                    .addedById(userId)
                    .description("Due transaction")
                    .amount(10.0)
                    .variableAmount(false)
                    .category(category)
                    .account(account)
                    .dayOfMonth(dayOfMonth)
                    .nextOccurrenceDate(pastDate)
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);

            recurringTransactionService.processDueRecurringTransactions();

            verify(recurringTransactionRepository,
                    timeout(Duration.ofSeconds(10).toMillis()).atLeastOnce()).saveAll(anyList());

            RecurringTransaction updated = recurringTransactionRepository.findByIdAndUserId(saved.id(), userId).orElseThrow();
            LocalDate expectedNextOccurrenceDate = today.plusMonths(1).withDayOfMonth(dayOfMonth);
            assertEquals(expectedNextOccurrenceDate, updated.nextOccurrenceDate());
        }

        @Test
        void givenProcessTwice_thenShouldExecuteOnlyOnce() {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");
            LocalDate today = LocalDate.now().atStartOfDay().toLocalDate();
            int dayOfMonth = today.plusMonths(1).lengthOfMonth() >= 15 ? 15 : today.plusMonths(1).lengthOfMonth();
            LocalDate pastDate = today.minusDays(1);

            RecurringTransaction recurringTransaction = RecurringTransaction.builder()
                    .updatedById(userId)
                    .addedById(userId)
                    .description("Due transaction")
                    .amount(10.0)
                    .variableAmount(false)
                    .category(category)
                    .account(account)
                    .dayOfMonth(dayOfMonth)
                    .nextOccurrenceDate(pastDate)
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            recurringTransactionRepository.save(recurringTransaction);

            recurringTransactionService.processDueRecurringTransactions();
            verify(recurringTransactionRepository, timeout(Duration.ofSeconds(10).toMillis()).atLeastOnce()).saveAll(anyList());
            recurringTransactionService.processDueRecurringTransactions();
            verify(recurringTransactionRepository, timeout(Duration.ofSeconds(10).toMillis()).times(1)).saveAll(anyList());
        }

        @Test
        void givenTenDueRecurringTransactions_thenProcessDueCreatesTenTransactions() throws Exception {
            UUID userId = UUID.randomUUID();
            Category category = createCategory(userId, "GROCERIES", TransactionType.EXPENSE, "local_grocery_store");
            Account account = createAccount(userId, "Cash Wallet");
            LocalDate pastDate = LocalDate.now().minusDays(1);

            for (int i = 0; i < 10; i++) {
                RecurringTransaction recurringTransaction = RecurringTransaction.builder()
                        .updatedById(userId)
                        .addedById(userId)
                        .description("Due transaction " + i)
                        .amount(10.0 + i)
                        .variableAmount(false)
                        .category(category)
                        .account(account)
                        .dayOfMonth(15)
                        .nextOccurrenceDate(pastDate)
                        .endDate(null)
                        .status(RecurringTransactionStatus.ACTIVE)
                        .createdAt(Instant.now())
                        .updatedAt(Instant.now())
                        .build();
                recurringTransactionRepository.save(recurringTransaction);
            }

            recurringTransactionService.processDueRecurringTransactions();

            // Wait for async processing to complete
            Thread.sleep(2000);

            mockMvc.perform(get("/api/transactions")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(10))
                    .andExpect(jsonPath("$.content.length()").value(10));
        }
    }

    private Category createCategory(UUID userId, String name, TransactionType type, String icon) {
        return categoryService.createCategory(CreateCategoryCommand.builder()
                .name(name)
                .type(type)
                .icon(icon)
                .userId(userId)
                .build());
    }

    private Account createAccount(UUID userId, String name) {
        return accountService.createAccount(CreateAccountCommand.builder()
                .name(name)
                .currency(Currency.getInstance("USD"))
                .type(AccountType.CASH)
                .userId(userId)
                .build()).account();
    }
}
