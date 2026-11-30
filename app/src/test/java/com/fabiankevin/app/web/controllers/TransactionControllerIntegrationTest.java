package com.fabiankevin.app.web.controllers;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.repositories.AccountRepository;
import com.fabiankevin.app.accounts.domain.services.AccountService;
import com.fabiankevin.app.accounts.domain.services.commands.CreateAccountCommand;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.repositories.CategoryRepository;
import com.fabiankevin.app.categories.domain.services.CategoryService;
import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.models.Transaction;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.persistence.TransactionRepository;
import com.fabiankevin.app.persistence.entities.TransactionEntity;
import com.fabiankevin.app.persistence.jpa_repositories.JpaTransactionRepository;
import com.fabiankevin.app.services.EntitlementService;
import com.fabiankevin.app.services.TransactionService;
import com.fabiankevin.app.services.commands.AddTransactionCommand;
import com.fabiankevin.app.services.commands.CreateCategoryCommand;
import com.fabiankevin.app.transactions.web.dtos.CreateBatchTransactionsRequest;
import com.fabiankevin.app.transactions.web.dtos.CreateTransactionRequest;
import com.fabiankevin.app.transactions.web.dtos.PatchTransactionRequest;
import com.fabiankevin.app.web.controllers.dtos.household.HouseholdResponse;
import com.fabiankevin.app.web.controllers.helper.HouseholdServiceTestHelper;
import com.fabiankevin.app.web.controllers.helper.TransactionServiceTestHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import static com.fabiankevin.app.accounts.domain.models.AccountType.E_WALLET;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionControllerIntegrationTest {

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
    private TransactionRepository transactionRepository;

    @Autowired
    private JpaTransactionRepository jpaTransactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    @Qualifier("defaultAccountService")
    private AccountService accountService;

    @Autowired
    @Qualifier("defaultCategoryService")
    private CategoryService categoryService;

    @Autowired
    @Qualifier("syncChangeAwareTransactionService")
    private TransactionService transactionService;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private HouseholdServiceTestHelper householdHelper;

    @Autowired
    private TransactionServiceTestHelper transactionHelper;
    @MockitoBean
    private EntitlementService entitlementService;

    private UUID userId;
    private Account account;
    private Category category;

    @BeforeEach
    void setup() {
        userId = UUID.randomUUID();
        jpaTransactionRepository.deleteAll();
        categoryRepository.deleteAllByUserId(userId);
        accountRepository.deleteAllByUserId(userId);

        account = accountService.createAccount(
                CreateAccountCommand.builder()
                        .name("GCASH")
                        .userId(userId)
                        .currency(Currency.getInstance("PHP"))
                        .type(E_WALLET)
                        .build()
        ).account();

        category = categoryService.createCategory(
                CreateCategoryCommand.builder()
                        .name("FOOD")
                        .type(TransactionType.EXPENSE)
                        .userId(userId)
                        .build()
        );
    }

    @Nested
    class CreateTransaction {

        @Test
        void givenValidRequest_shouldReturnCreatedTransaction() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Dinner")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
                    .andExpect(header().string("Location", matchesPattern("http://localhost/api/transactions/[-a-f0-9]{36}")))
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.description").value("Dinner"))
                    .andExpect(jsonPath("$.amount.value").value(100))
                    .andExpect(jsonPath("$.amount.currency").value("PHP"))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-01-01"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.name").value("GCASH"))
                    .andExpect(jsonPath("$.account.currency").value("PHP"))
                    .andExpect(jsonPath("$.account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$.account.user.firstName").value("John"))
                    .andExpect(jsonPath("$.account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("FOOD"))
                    .andExpect(jsonPath("$.category.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.addedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.createdAt").exists())
                    .andExpect(jsonPath("$.updatedAt").exists());
        }

        @Test
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Dinner")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNonExistentAccount_shouldReturnNotFound() throws Exception {
            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Dinner")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(UUID.randomUUID())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
        void givenNonExistentCategory_shouldReturnNotFound() throws Exception {
            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Dinner")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(UUID.randomUUID())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
        void givenValidRequestWithMinimalFields_shouldReturnCreated() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
                    .andExpect(header().string("Location", matchesPattern("http://localhost/api/transactions/[-a-f0-9]{36}")))
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.description").isEmpty())
                    .andExpect(jsonPath("$.amount.value").value(100))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-01-01"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()));
        }

        @Test
        void givenValidRequestWithExplicitId_shouldReturnCreatedWithProvidedId() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            UUID explicitTransactionId = UUID.randomUUID();
            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .id(explicitTransactionId)
                    .amount(100)
                    .description("Dinner with explicit id")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
                    .andExpect(header().string("Location", matchesPattern("http://localhost/api/transactions/[-a-f0-9]{36}")))
                    .andExpect(jsonPath("$.id").value(explicitTransactionId.toString()))
                    .andExpect(jsonPath("$.description").value("Dinner with explicit id"))
                    .andExpect(jsonPath("$.amount.value").value(100))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-01-01"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()));
        }

        @ParameterizedTest
        @MethodSource("badInputRequests")
        void givenBadInputs_shouldReturnBadRequest(CreateTransactionRequest request) throws Exception {
            mockMvc.perform(post("/api/transactions")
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

        static CreateTransactionRequest[] badInputRequests() {
            return new CreateTransactionRequest[]{
                    CreateTransactionRequest.builder()
                            .amount(0)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(UUID.randomUUID())
                            .accountId(UUID.randomUUID())
                            .build(),
                    CreateTransactionRequest.builder()
                            .amount(-100)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(UUID.randomUUID())
                            .accountId(UUID.randomUUID())
                            .build(),
                    CreateTransactionRequest.builder()
                            .amount(100)
                            .description("Dinner")
                            .transactionDate(null)
                            .categoryId(UUID.randomUUID())
                            .accountId(UUID.randomUUID())
                            .build(),
                    CreateTransactionRequest.builder()
                            .amount(100)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(null)
                            .accountId(UUID.randomUUID())
                            .build(),
                    CreateTransactionRequest.builder()
                            .amount(100)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(UUID.randomUUID())
                            .accountId(null)
                            .build(),
                    CreateTransactionRequest.builder()
                            .amount(100)
                            .description("Dinner".repeat(100))
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(UUID.randomUUID())
                            .accountId(UUID.randomUUID())
                            .build()
            };
        }

        @Test
        void givenAccountBelongsToOtherUser_shouldReturnNotFound() throws Exception {
            UUID otherUserId = UUID.randomUUID();

            Account otherUserAccount = accountService.createAccount(
                    CreateAccountCommand.builder()
                            .name("OTHER WALLET")
                            .userId(otherUserId)
                            .currency(Currency.getInstance("PHP"))
                            .type(E_WALLET)
                            .build()
            ).account();

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Dinner")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(otherUserAccount.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
        void givenCategoryBelongsToOtherUserAndNotSystem_shouldReturnNotFound() throws Exception {
            UUID otherUserId = UUID.randomUUID();

            Category otherUserCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("ENTERTAINMENT")
                            .type(TransactionType.EXPENSE)
                            .userId(otherUserId)
                            .build()
            );

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description("Movie")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(otherUserCategory.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
        void givenSystemCategory_shouldReturnCreated() throws Exception {
            UUID otherUserId = UUID.randomUUID();

            Category systemCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("SYSTEM FOOD")
                            .type(TransactionType.EXPENSE)
                            .userId(otherUserId)
                            .build()
            );

            Category systemCategoryWithFlag = systemCategory.withSystem(true);
            categoryRepository.update(systemCategoryWithFlag);

            User mockUser = User.builder()
                    .id(userId)
                    .firstName("Jane")
                    .lastName("Smith")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(50)
                    .description("System food purchase")
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(systemCategory.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
                    .andExpect(header().string("Location", matchesPattern("http://localhost/api/transactions/[-a-f0-9]{36}")))
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.amount.value").value(50))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.category.id").value(systemCategory.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("SYSTEM FOOD"));
        }

        @Test
        void givenRequestWithSpecialCharactersInDescription_shouldReturnCreated() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            String specialDescription = "Dinner @ restaurant & bar (₱100) — <special> chars!";

            CreateTransactionRequest request = CreateTransactionRequest.builder()
                    .amount(100)
                    .description(specialDescription)
                    .transactionDate(LocalDate.of(2026, 1, 1))
                    .categoryId(category.id())
                    .accountId(account.id())
                    .build();

            mockMvc.perform(post("/api/transactions")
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
                    .andExpect(jsonPath("$.description").value(specialDescription));
        }
    }

    @Nested
    class GetSummary {

        @Test
        void givenValidParams_shouldReturnSummary() throws Exception {
            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(50)
                            .description("Lunch")
                            .transactionDate(LocalDate.of(2026, 1, 15))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(73)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 6, 20))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2026-01-01")
                            .param("to", "2026-12-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("CATEGORY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points[0].label").value("FOOD"))
                    .andExpect(jsonPath("$.points[0].total").value(123));
        }

        @Test
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2026-01-01")
                            .param("to", "2026-12-31"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNoTransactions_shouldReturnEmptySummary() throws Exception {
            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2026-01-01")
                            .param("to", "2026-12-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("CATEGORY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points").isEmpty());
        }

        @Test
        void givenDailySummaryType_shouldReturnDailyPoints() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 30, null, LocalDate.of(2026, 3, 10));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 20, null, LocalDate.of(2026, 3, 10));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 50, null, LocalDate.of(2026, 3, 15));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "DAILY")
                            .param("from", "2026-03-01")
                            .param("to", "2026-03-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("DAILY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points.length()").value(2))
                    .andExpect(jsonPath("$.points[*].label", hasItems("10", "15")))
                    .andExpect(jsonPath("$.points[0].total", closeTo(-50.0, 0.01)))
                    .andExpect(jsonPath("$.points[1].total", closeTo(-50.0, 0.01)));
        }

        @Test
        void givenMonthlySummaryType_shouldReturnMonthlyPoints() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 100, null, LocalDate.of(2026, 1, 5));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 200, null, LocalDate.of(2026, 2, 15));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 150, null, LocalDate.of(2026, 2, 28));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "MONTHLY")
                            .param("from", "2026-01-01")
                            .param("to", "2026-12-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("MONTHLY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points.length()").value(2))
                    .andExpect(jsonPath("$.points[0].label").value("JANUARY"))
                    .andExpect(jsonPath("$.points[0].total").value(100))
                    .andExpect(jsonPath("$.points[1].label").value("FEBRUARY"))
                    .andExpect(jsonPath("$.points[1].total").value(350));
        }

        @Test
        void givenYearlySummaryType_shouldReturnYearlyPoints() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.INCOME, 5000, null, LocalDate.of(2025, 6, 1));
            transactionHelper.createTransaction(userId, TransactionType.INCOME, 6000, null, LocalDate.of(2026, 1, 15));
            transactionHelper.createTransaction(userId, TransactionType.INCOME, 7000, null, LocalDate.of(2026, 8, 30));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "YEARLY")
                            .param("from", "2025-01-01")
                            .param("to", "2026-12-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("YEARLY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points.length()").value(2))
                    .andExpect(jsonPath("$.points[0].label").value("2025"))
                    .andExpect(jsonPath("$.points[0].total").value(5000))
                    .andExpect(jsonPath("$.points[1].label").value("2026"))
                    .andExpect(jsonPath("$.points[1].total").value(13000));
        }

        @Test
        void givenDateRangeExcludesTransactions_shouldReturnEmptyPoints() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 100, null, LocalDate.of(2026, 6, 15));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2027-01-01")
                            .param("to", "2027-12-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("CATEGORY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points").isEmpty());
        }

        @Test
        void givenMultipleCategories_shouldReturnAggregatedByCategory() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 40, "Food", LocalDate.of(2026, 5, 1));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 60, "Food", LocalDate.of(2026, 5, 20));
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 80, "Transport", LocalDate.of(2026, 5, 10));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2026-05-01")
                            .param("to", "2026-05-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("CATEGORY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points.length()").value(2))
                    .andExpect(jsonPath("$.points[*].label", hasItems("Food", "Transport")))
                    .andExpect(jsonPath("$.points[0].total", closeTo(100.0, 0.01)))
                    .andExpect(jsonPath("$.points[1].total", closeTo(80.0, 0.01)));
        }

        @Test
        void givenMixedTransactionTypes_shouldReturnAggregatedByCategory() throws Exception {
            transactionHelper.createTransaction(userId, TransactionType.EXPENSE, 100, "Food", LocalDate.of(2026, 7, 1));
            transactionHelper.createTransaction(userId, TransactionType.INCOME, 500, "Salary", LocalDate.of(2026, 7, 15));

            mockMvc.perform(get("/api/transactions/summary")
                            .param("type", "CATEGORY")
                            .param("from", "2026-07-01")
                            .param("to", "2026-07-31")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("CATEGORY"))
                    .andExpect(jsonPath("$.points").isArray())
                    .andExpect(jsonPath("$.points.length()").value(2))
                    .andExpect(jsonPath("$.points[*].label", hasItems("Food", "Salary")))
                    .andExpect(jsonPath("$.points[0].total", closeTo(100.0, 0.01)))
                    .andExpect(jsonPath("$.points[1].total", closeTo(500.0, 0.01)));
        }
    }

    @Nested
    class GetTransactions {

        @Test
        void givenTransactionsExist_shouldReturnPagedResponse() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("t1")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(200)
                            .description("t2")
                            .transactionDate(LocalDate.of(2026, 1, 2))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(get("/api/transactions")
                            .param("page", "0")
                            .param("size", "2")
                            .param("sort", "transactionDate")
                            .param("direction", "ASC")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.page").value(0))
                    .andExpect(jsonPath("$.size").value(2))
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.totalPages").value(1))
                    .andExpect(jsonPath("$.content[0].description").value("t1"))
                    .andExpect(jsonPath("$.content[1].description").value("t2"))
                    .andExpect(jsonPath("$.content[0].account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.content[0].account.name").value("GCASH"))
                    .andExpect(jsonPath("$.content[0].account.currency").value("PHP"))
                    .andExpect(jsonPath("$.content[0].account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[0].account.user.firstName").value("John"))
                    .andExpect(jsonPath("$.content[0].account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.content[0].addedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[0].addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.content[0].addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.content[0].updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[0].updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.content[0].updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.content[1].account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.content[1].account.name").value("GCASH"))
                    .andExpect(jsonPath("$.content[1].account.currency").value("PHP"))
                    .andExpect(jsonPath("$.content[1].account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[1].account.user.firstName").value("John"))
                    .andExpect(jsonPath("$.content[1].account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.content[1].addedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[1].addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.content[1].addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.content[1].updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.content[1].updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.content[1].updatedBy.lastName").value("Doe"));
        }

        @Test
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            mockMvc.perform(get("/api/transactions")
                            .param("page", "0")
                            .param("size", "2")
                            .param("sort", "transactionDate")
                            .param("direction", "ASC"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNoTransactions_shouldReturnEmptyPage() throws Exception {
            mockMvc.perform(get("/api/transactions")
                            .param("page", "0")
                            .param("size", "10")
                            .param("sort", "transactionDate")
                            .param("direction", "ASC")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content.length()").value(0))
                    .andExpect(jsonPath("$.page").value(0))
                    .andExpect(jsonPath("$.size").value(10))
                    .andExpect(jsonPath("$.totalElements").value(0))
                    .andExpect(jsonPath("$.totalPages").value(0));
        }

        @Test
        void givenTransactionTypeFilter_shouldReturnFilteredTransactions() throws Exception {
            Category incomeCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("SALARY")
                            .type(TransactionType.INCOME)
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("expense")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(500)
                            .description("income")
                            .transactionDate(LocalDate.of(2026, 1, 2))
                            .categoryId(incomeCategory.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(get("/api/transactions")
                            .param("type", "EXPENSE")
                            .param("page", "0")
                            .param("size", "10")
                            .param("sort", "transactionDate")
                            .param("direction", "ASC")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].description").value("expense"))
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        void givenUserWithPartyMembers_shouldReturnConsolidatedTransactions() throws Exception {
            UUID partyLeaderId = UUID.randomUUID();
            UUID inviteeId = UUID.randomUUID();

            // Set up user mocks before party operations
            User leaderUser = User.builder()
                    .id(partyLeaderId)
                    .firstName("Alice")
                    .lastName("Johnson")
                    .build();

            User inviteeUser = User.builder()
                    .id(inviteeId)
                    .firstName("Bob")
                    .lastName("Williams")
                    .build();

            when(userClient.getUserByEmail("invitee@example.com")).thenReturn(inviteeUser);
            when(userClient.getUsersByIds(any())).thenReturn(List.of(leaderUser, inviteeUser));

            // Create party and invite + accept
            HouseholdResponse party = householdHelper.createHouseHold(partyLeaderId);
            householdHelper.inviteAndAccept(party.id(), partyLeaderId, inviteeId, "invitee@example.com");

            // Create accounts for both users
            Account leaderAccount = accountService.createAccount(
                    CreateAccountCommand.builder()
                            .name("LEADER WALLET")
                            .userId(partyLeaderId)
                            .currency(Currency.getInstance("PHP"))
                            .type(E_WALLET)
                            .build()
            ).account();

            Account inviteeAccount = accountService.createAccount(
                    CreateAccountCommand.builder()
                            .name("INVITEE WALLET")
                            .userId(inviteeId)
                            .currency(Currency.getInstance("PHP"))
                            .type(E_WALLET)
                            .build()
            ).account();

            // Create categories for both users
            Category leaderCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("LEADER FOOD")
                            .type(TransactionType.EXPENSE)
                            .userId(partyLeaderId)
                            .build()
            );

            Category inviteeCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("INVITEE FOOD")
                            .type(TransactionType.EXPENSE)
                            .userId(inviteeId)
                            .build()
            );

            // Create transactions for both users
            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("Leader transaction")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(leaderCategory.id())
                            .accountId(leaderAccount.id())
                            .userId(partyLeaderId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(200)
                            .description("Invitee transaction")
                            .transactionDate(LocalDate.of(2026, 1, 2))
                            .categoryId(inviteeCategory.id())
                            .accountId(inviteeAccount.id())
                            .userId(inviteeId)
                            .build()
            );

            // Query as party leader — should see both transactions
            mockMvc.perform(get("/api/transactions")
                            .param("page", "0")
                            .param("size", "10")
                            .param("sort", "transactionDate")
                            .param("direction", "ASC")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", partyLeaderId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.totalElements").value(2))

                    // Leader transaction (index 0) — user details
                    .andExpect(jsonPath("$.content[0].description").value("Leader transaction"))
                    .andExpect(jsonPath("$.content[0].account.id").value(leaderAccount.id().toString()))
                    .andExpect(jsonPath("$.content[0].account.name").value("LEADER WALLET"))
                    .andExpect(jsonPath("$.content[0].account.user.id").value(partyLeaderId.toString()))
                    .andExpect(jsonPath("$.content[0].account.user.firstName").value("Alice"))
                    .andExpect(jsonPath("$.content[0].account.user.lastName").value("Johnson"))
                    .andExpect(jsonPath("$.content[0].addedBy.id").value(partyLeaderId.toString()))
                    .andExpect(jsonPath("$.content[0].addedBy.firstName").value("Alice"))
                    .andExpect(jsonPath("$.content[0].addedBy.lastName").value("Johnson"))
                    .andExpect(jsonPath("$.content[0].updatedBy.id").value(partyLeaderId.toString()))
                    .andExpect(jsonPath("$.content[0].updatedBy.firstName").value("Alice"))
                    .andExpect(jsonPath("$.content[0].updatedBy.lastName").value("Johnson"))

                    // Invitee transaction (index 1) — user details
                    .andExpect(jsonPath("$.content[1].description").value("Invitee transaction"))
                    .andExpect(jsonPath("$.content[1].account.id").value(inviteeAccount.id().toString()))
                    .andExpect(jsonPath("$.content[1].account.name").value("INVITEE WALLET"))
                    .andExpect(jsonPath("$.content[1].account.user.id").value(inviteeId.toString()))
                    .andExpect(jsonPath("$.content[1].account.user.firstName").value("Bob"))
                    .andExpect(jsonPath("$.content[1].account.user.lastName").value("Williams"))
                    .andExpect(jsonPath("$.content[1].addedBy.id").value(inviteeId.toString()))
                    .andExpect(jsonPath("$.content[1].addedBy.firstName").value("Bob"))
                    .andExpect(jsonPath("$.content[1].addedBy.lastName").value("Williams"))
                    .andExpect(jsonPath("$.content[1].updatedBy.id").value(inviteeId.toString()))
                    .andExpect(jsonPath("$.content[1].updatedBy.firstName").value("Bob"))
                    .andExpect(jsonPath("$.content[1].updatedBy.lastName").value("Williams"));
        }
    }

    @Nested
    class GetTransactionById {

        @Test
        void givenExistingId_shouldReturnTransaction() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("test transaction")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(get("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(created.id().toString()))
                    .andExpect(jsonPath("$.description").value("test transaction"))
                    .andExpect(jsonPath("$.amount.value").value(100))
                    .andExpect(jsonPath("$.amount.currency").value("PHP"))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-01-01"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.name").value("GCASH"))
                    .andExpect(jsonPath("$.account.currency").value("PHP"))
                    .andExpect(jsonPath("$.account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$.account.user.firstName").value("John"))
                    .andExpect(jsonPath("$.account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("FOOD"))
                    .andExpect(jsonPath("$.category.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.addedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.createdAt").exists())
                    .andExpect(jsonPath("$.updatedAt").exists());
        }

        @Test
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(get("/api/transactions/" + id))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNonExistentId_shouldReturnNotFound() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(get("/api/transactions/" + id)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class PatchTransaction {

        @Test
        void givenPatchAllFields_shouldReturnUpdatedTransaction() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Category newCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("TRANSPORT")
                            .type(TransactionType.EXPENSE)
                            .userId(userId)
                            .build()
            );

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .amount(250.0)
                    .description("Fully updated description")
                    .transactionDate(LocalDate.of(2026, 6, 15))
                    .categoryId(newCategory.id())
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(created.id().toString()))
                    .andExpect(jsonPath("$.description").value("Fully updated description"))
                    .andExpect(jsonPath("$.amount.value").value(250))
                    .andExpect(jsonPath("$.amount.currency").value("PHP"))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-06-15"))
                    .andExpect(jsonPath("$.account.id").value(account.id().toString()))
                    .andExpect(jsonPath("$.account.user.id").value(userId.toString()))
                    .andExpect(jsonPath("$.account.user.firstName").value("John"))
                    .andExpect(jsonPath("$.account.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.category.id").value(newCategory.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("TRANSPORT"))
                    .andExpect(jsonPath("$.addedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"));
        }

        @ParameterizedTest
        @ValueSource(doubles = {0.0, -100.0})
        void givenPatchWithNonPositiveAmount_shouldReturnBadRequest(Double amount) throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .amount(amount)
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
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
        void givenPatchNonExistentAccount_shouldReturnNotFound() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .accountId(UUID.randomUUID())
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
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
        void givenPatchNonExistentCategory_shouldReturnNotFound() throws Exception {
            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .categoryId(UUID.randomUUID())
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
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
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .description("Updated description")
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void givenNonExistentId_shouldReturnNotFound() throws Exception {
            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .description("Updated description")
                    .build();

            mockMvc.perform(patch("/api/transactions/" + UUID.randomUUID())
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
        void givenPatchPartialFields_shouldReturnUpdatedFields() throws Exception {
            Category newCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("TRANSPORT")
                            .type(TransactionType.EXPENSE)
                            .userId(userId)
                            .build()
            );

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .amount(250.0)
                    .categoryId(newCategory.id())
                    .transactionDate(LocalDate.of(2026, 3, 15))
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(created.id().toString()))
                    .andExpect(jsonPath("$.description").value("original"))
                    .andExpect(jsonPath("$.amount.value").value(250))
                    .andExpect(jsonPath("$.amount.currency").value("PHP"))
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.transactionDate").value("2026-03-15"))
                    .andExpect(jsonPath("$.category.id").value(newCategory.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("TRANSPORT"));
        }

        @Test
        void givenPatchToSystemCategory_shouldReturnUpdatedTransaction() throws Exception {
            Category systemCategory = categoryRepository.save(
                    Category.builder()
                            .name("SYSTEM TRANSPORT")
                            .type(TransactionType.EXPENSE)
                            .userId(null)
                            .active(true)
                            .system(true)
                            .icon("transport")
                            .createdAt(Instant.now())
                            .updatedAt(Instant.now())
                            .build()
            );

            User mockUser = User.builder()
                    .id(userId)
                    .firstName("John")
                    .lastName("Doe")
                    .build();

            when(userClient.getUsersByIds(any())).thenReturn(List.of(mockUser));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("original")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            PatchTransactionRequest request = PatchTransactionRequest.builder()
                    .categoryId(systemCategory.id())
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(created.id().toString()))
                    .andExpect(jsonPath("$.category.id").value(systemCategory.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("SYSTEM TRANSPORT"))
                    .andExpect(jsonPath("$.category.system").value(true))
                    .andExpect(jsonPath("$.updatedBy.id").value(userId.toString()))
                    .andExpect(jsonPath("$.updatedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.updatedBy.lastName").value("Doe"));
        }

        @Test
        void givenTransactionOwnedByUserA_whenUserBPatchesInSameHousehold_thenReturnOk() throws Exception {
            UUID userA = UUID.randomUUID();
            UUID userB = UUID.randomUUID();

            // Set up user mocks for household invitation flow
            User userAMock = User.builder().id(userA).firstName("Alice").lastName("Smith").build();
            User userBMock = User.builder().id(userB).firstName("Bob").lastName("Jones").build();
            when(userClient.getUserByEmail("userb@example.com")).thenReturn(userBMock);
            when(userClient.getUsersByIds(any())).thenReturn(List.of(userAMock, userBMock));

            // userA and userB are in the same household
            HouseholdResponse householdResponse = householdHelper.createHouseHold(userA);
            householdHelper.inviteAndAccept(householdResponse.id(), userA, userB, "userb@example.com");

            // Create account and category for userA, create transaction
            Account userAAccount = accountService.createAccount(
                    CreateAccountCommand.builder()
                            .name("UserA Wallet")
                            .userId(userA)
                            .currency(Currency.getInstance("PHP"))
                            .type(E_WALLET)
                            .build()
            ).account();

            Category userACategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("FOOD")
                            .type(TransactionType.EXPENSE)
                            .userId(userA)
                            .build()
            );

            when(userClient.getUsersByIds(any())).thenReturn(List.of(userAMock));

            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(200)
                            .description("Lunch")
                            .transactionDate(LocalDate.of(2026, 3, 15))
                            .categoryId(userACategory.id())
                            .accountId(userAAccount.id())
                            .userId(userA)
                            .build()
            );

            // userB (same household) patches userA's transaction → should succeed
            PatchTransactionRequest patchRequest = PatchTransactionRequest.builder()
                    .amount(250.0)
                    .description("Modified by userB")
                    .build();

            mockMvc.perform(patch("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userB)
                                            .claim("scope", List.of())))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(patchRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(created.id().toString()))
                    .andExpect(jsonPath("$.amount.value").value(250.0))
                    .andExpect(jsonPath("$.description").value("Modified by userB"));
        }
    }

    @Nested
    class DeleteTransaction {

        @Test
        void givenExistingTransaction_shouldReturnNoContent() throws Exception {
            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("to delete")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(delete("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isNoContent());

            transactionRepository.findById(created.id())
                    .ifPresent(t -> org.junit.jupiter.api.Assertions.fail("Transaction should be deleted"));
        }

        @Test
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("to delete")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(delete("/api/transactions/" + created.id()))
                    .andExpect(status().isUnauthorized());

            // Verify transaction still exists
            org.junit.jupiter.api.Assertions.assertNotNull(
                    transactionRepository.findById(created.id()).orElse(null),
                    "Transaction should not be deleted"
            );
        }

        @Test
        void givenNonExistentId_shouldReturnNotFound() throws Exception {
            mockMvc.perform(delete("/api/transactions/" + UUID.randomUUID())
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
        void givenTransactionOwnedByUserA_whenUserBDeletesInSameHousehold_thenReturnNoContent() throws Exception {
            UUID userA = UUID.randomUUID();
            UUID userB = UUID.randomUUID();

            // Set up user mocks for household invitation flow
            User userAMock = User.builder().id(userA).firstName("Alice").lastName("Smith").build();
            User userBMock = User.builder().id(userB).firstName("Bob").lastName("Jones").build();
            when(userClient.getUserByEmail("userb2@example.com")).thenReturn(userBMock);
            when(userClient.getUsersByIds(any())).thenReturn(List.of(userAMock, userBMock));

            // userA and userB are in the same household
            HouseholdResponse householdResponse = householdHelper.createHouseHold(userA);
            householdHelper.inviteAndAccept(householdResponse.id(), userA, userB, "userb2@example.com");

            // Create account and category for userA, create transaction
            Account userAAccount = accountService.createAccount(
                    CreateAccountCommand.builder()
                            .name("UserA Wallet")
                            .userId(userA)
                            .currency(Currency.getInstance("PHP"))
                            .type(E_WALLET)
                            .build()
            ).account();

            // userB needs a category (addTransaction requires category belongs to adding user)
            Category userBCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("FOOD")
                            .type(TransactionType.EXPENSE)
                            .userId(userB)
                            .build()
            );

            when(userClient.getUsersByIds(any())).thenReturn(List.of(userBMock));

            // userB creates the transaction (so userB is addedBy, account belongs to userA)
            Transaction created = transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(300)
                            .description("Dinner")
                            .transactionDate(LocalDate.of(2026, 4, 1))
                            .categoryId(userBCategory.id())
                            .accountId(userAAccount.id())
                            .userId(userB)
                            .build()
            );

            // Verify transaction exists before deletion attempt
            org.junit.jupiter.api.Assertions.assertNotNull(
                    transactionRepository.findById(created.id()).orElse(null),
                    "Transaction should exist before deletion attempt");

            // userB (same household) deletes the transaction they added (account owned by userA) → should succeed
            mockMvc.perform(delete("/api/transactions/" + created.id())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userB)
                                            .claim("scope", List.of()))))
                    .andExpect(status().isNoContent());

            // Verify transaction is actually deleted
            org.junit.jupiter.api.Assertions.assertNull(
                    transactionRepository.findById(created.id()).orElse(null),
                    "Transaction should be deleted after successful deletion attempt");
        }
    }

    @Nested
    class GetTransactionsWithFilter {

        @ParameterizedTest
        @EnumSource(TransactionType.class)
        void givenTransactionTypeFilter_shouldPassTypeToService(TransactionType type) throws Exception {
            Category incomeCategory = categoryService.createCategory(
                    CreateCategoryCommand.builder()
                            .name("SALARY")
                            .type(TransactionType.INCOME)
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(100)
                            .description("expense")
                            .transactionDate(LocalDate.of(2026, 1, 1))
                            .categoryId(category.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            transactionService.addTransaction(
                    AddTransactionCommand.builder()
                            .amount(500)
                            .description("income")
                            .transactionDate(LocalDate.of(2026, 1, 2))
                            .categoryId(incomeCategory.id())
                            .accountId(account.id())
                            .userId(userId)
                            .build()
            );

            mockMvc.perform(get("/api/transactions")
                            .param("type", type.name())
                            .param("page", "0")
                            .param("size", "10")
                            .param("direction", "ASC")
                            .param("sort", "transactionDate")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    )))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
    }

    @Nested
    class CreateBatchTransactions {

        @Test
        void givenMultipleNewTransactions_shouldReturnOkAndCreateAll() throws Exception {
            CreateBatchTransactionsRequest request = CreateBatchTransactionsRequest.builder()
                    .transactions(List.of(
                            CreateTransactionRequest.builder()
                                    .amount(50.0)
                                    .description("First transaction")
                                    .transactionDate(LocalDate.of(2026, 1, 1))
                                    .categoryId(category.id())
                                    .accountId(account.id())
                                    .build(),
                            CreateTransactionRequest.builder()
                                    .amount(100.0)
                                    .description("Second transaction")
                                    .transactionDate(LocalDate.of(2026, 1, 2))
                                    .categoryId(category.id())
                                    .accountId(account.id())
                                    .build()
                    ))
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/transactions/batch")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isOk());

            List<Transaction> transactions = jpaTransactionRepository.findAll().stream()
                    .map(TransactionEntity::toModel)
                    .toList();
            org.junit.jupiter.api.Assertions.assertEquals(2L, transactions.size());
        }

        @Test
        void givenCategoryNotFoundInBatch_shouldReturnNotFound() throws Exception {
            CreateBatchTransactionsRequest request = CreateBatchTransactionsRequest.builder()
                    .transactions(List.of(
                            CreateTransactionRequest.builder()
                                    .amount(50.0)
                                    .description("Invalid category")
                                    .transactionDate(LocalDate.of(2026, 1, 1))
                                    .categoryId(UUID.randomUUID())
                                    .accountId(account.id())
                                    .build()
                    ))
                    .build();

            mockMvc.perform(post("/api/transactions/batch")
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
        void givenNoJwt_shouldReturnUnauthorized() throws Exception {
            CreateBatchTransactionsRequest request = CreateBatchTransactionsRequest.builder()
                    .transactions(List.of(
                            CreateTransactionRequest.builder()
                                    .amount(50.0)
                                    .description("Unauthorized batch")
                                    .transactionDate(LocalDate.of(2026, 1, 1))
                                    .categoryId(category.id())
                                    .accountId(account.id())
                                    .build()
                    ))
                    .build();

            mockMvc.perform(post("/api/transactions/batch")
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }
    }
}
