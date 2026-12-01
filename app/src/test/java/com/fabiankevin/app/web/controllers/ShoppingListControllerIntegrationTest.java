package com.fabiankevin.app.web.controllers;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.repositories.CategoryRepository;
import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EntityType;
import com.fabiankevin.app.models.enums.ItemPriority;
import com.fabiankevin.app.models.enums.ShoppingListStatus;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.shopping_list.ShoppingItem;
import com.fabiankevin.app.models.shopping_list.ShoppingList;
import com.fabiankevin.app.models.shopping_list.ShoppingListSummary;
import com.fabiankevin.app.persistence.ShoppingListRepository;
import com.fabiankevin.app.services.ShoppingListService;
import com.fabiankevin.app.services.shopping_list.commands.CreateShoppingListCommand;
import com.fabiankevin.app.sync_devices.domain.models.SyncChange;
import com.fabiankevin.app.sync_devices.domain.models.SyncChangeOperationType;
import com.fabiankevin.app.sync_devices.persistence.JpaSyncChangeRepository;
import com.fabiankevin.app.sync_devices.persistence.entities.SyncChangeEntity;
import com.fabiankevin.app.web.controllers.dtos.shopping_list.CompleteShoppingListRequest;
import com.fabiankevin.app.web.controllers.dtos.shopping_list.CreateShoppingItemRequest;
import com.fabiankevin.app.web.controllers.dtos.shopping_list.CreateShoppingListRequest;
import com.fabiankevin.app.web.controllers.dtos.shopping_list.PatchShoppingItemRequest;
import com.fabiankevin.app.web.controllers.dtos.shopping_list.PatchShoppingListRequest;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ShoppingListControllerIntegrationTest {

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
    private CategoryRepository categoryRepository;

    @Autowired
    @Qualifier("syncChangeAwareShoppingListService")
    private ShoppingListService shoppingListService;

    @Autowired
    private ShoppingListRepository shoppingListRepository;

    @Autowired
    private JpaSyncChangeRepository jpaSyncChangeRepository;

    @Autowired
    private JsonMapper jsonMapper;

    @Nested
    class CreateShoppingList {

        @Test
        void givenValidRequest_thenReturnCreatedWithSummary() throws Exception {
            UUID userId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(200.0)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/shopping-lists")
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
                    .andExpect(jsonPath("$.name").value("Groceries"))
                    .andExpect(jsonPath("$.description").value("Weekly groceries"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.budget").value(200.0))
                    .andExpect(jsonPath("$.category").exists())
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("Food"))
                    .andExpect(jsonPath("$.category.icon").value("shopping-cart"))
                    .andExpect(jsonPath("$.category.active").value(true))
                    .andExpect(jsonPath("$.category.system").value(false))
                    .andExpect(jsonPath("$.user").exists())
                    .andExpect(jsonPath("$.user.id").isNotEmpty())
                    .andExpect(jsonPath("$.user.firstName").value("John"))
                    .andExpect(jsonPath("$.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.user.initial").value("JD"))
                    .andExpect(jsonPath("$.updatedBy").exists())
                    .andExpect(jsonPath("$.updatedBy.id").isNotEmpty())
                    .andExpect(jsonPath("$.createdAt").exists())
                    .andExpect(jsonPath("$.updatedAt").exists());
        }

        @Test
        void givenValidRequest_thenCreatesSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(200.0)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            String responseBody = mockMvc.perform(post("/api/shopping-lists")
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

            UUID shoppingListId = UUID.fromString(jsonMapper.readTree(responseBody).get("id").asText());

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.SHOPPING_LISTS)
                    .filter(change -> change.getEntityId().equals(shoppingListId))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.CREATE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            Assertions.assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            Assertions.assertThat(syncChange.userId()).isEqualTo(userId);
            Assertions.assertThat(syncChange.entityType()).isEqualTo(EntityType.SHOPPING_LISTS);
            Assertions.assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.CREATE);
            Assertions.assertThat(syncChange.payload()).isNotEmpty();
            Assertions.assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenZeroBudget_thenReturnCreatedWithZeroBudget() throws Exception {
            UUID userId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(0.0)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/shopping-lists")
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
                    .andExpect(jsonPath("$.budget").value(0.0));
        }

        @Test
        void givenNoJwt_thenReturnForbidden() throws Exception {
            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .budget(200.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists")
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }

        // Pre-built validation error requests keyed by label for parameterized test
        private static final Map<String, CreateShoppingListRequest> VALIDATION_ERROR_REQUESTS = Map.of(
                "blankName", CreateShoppingListRequest.builder().name(null).description("Weekly groceries").budget(200.0).build(),
                "emptyName", CreateShoppingListRequest.builder().name("").description("Weekly groceries").budget(200.0).build(),
                "nameExceeds64Chars", CreateShoppingListRequest.builder().name("a".repeat(65)).description("Weekly groceries").budget(200.0).build(),
                "nullCategoryId", CreateShoppingListRequest.builder().name("Groceries").description("Weekly groceries").budget(200.0).build(),
                "negativeBudget", CreateShoppingListRequest.builder().name("Groceries").description("Weekly groceries").categoryId(UUID.randomUUID()).budget(-50.0).build(),
                "descriptionExceeds128Chars", CreateShoppingListRequest.builder().name("Groceries").description("a".repeat(129)).budget(200.0).build()
        );

        static Stream<Arguments> validationErrorCases() {
            return VALIDATION_ERROR_REQUESTS.entrySet().stream()
                    .map(e -> Arguments.of(e.getKey(), e.getValue()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("validationErrorCases")
        void givenValidationErrorCase_thenReturnBadRequest(
                String label,
                CreateShoppingListRequest request) throws Exception {

            mockMvc.perform(post("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", UUID.randomUUID())
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void givenCategoryBelongsToDifferentUser_thenReturnNotFound() throws Exception {
            UUID currentUserId = UUID.randomUUID();
            UUID otherUserId = UUID.randomUUID();

            Category category = createCategory(otherUserId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(200.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", currentUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenNegativeBudget_thenReturnBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(-50.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists")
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
        void givenNonExistentCategoryId_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(UUID.randomUUID())
                    .budget(200.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists")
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
        void givenSharedWithUserIdsButUserClientReturnsEmpty_thenReturnCreatedWithNullUser() throws Exception {
            UUID userId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(100.0)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of());

            mockMvc.perform(post("/api/shopping-lists")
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
                    .andExpect(jsonPath("$.name").value("Groceries"));
        }

        @Test
        void givenRequestWithExplicitId_thenUsesProvidedId() throws Exception {
            UUID userId = UUID.randomUUID();
            UUID explicitId = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            CreateShoppingListRequest request = CreateShoppingListRequest.builder()
                    .id(explicitId)
                    .name("Groceries")
                    .description("Weekly groceries")
                    .categoryId(category.id())
                    .budget(200.0)
                    .build();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(post("/api/shopping-lists")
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
                    .andExpect(jsonPath("$.name").value("Groceries"));
        }
    }

    @Nested
    class CompleteShoppingList {

        @Test
        void givenExistingList_thenReturnOkWithCompletedList() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CompleteShoppingListRequest request = CompleteShoppingListRequest.builder()
                    .finalAmount(185.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/complete", shoppingListId)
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
                    .andExpect(jsonPath("$.id").value(shoppingListId.toString()))
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.finalAmount").value(185.0))
                    .andExpect(jsonPath("$.completedAt").exists());

            ShoppingList saved = shoppingListRepository.findById(shoppingListId).get();
            Assertions.assertThat(saved.status()).isEqualTo(ShoppingListStatus.COMPLETED);
            Assertions.assertThat(saved.finalAmount()).isEqualTo(185.0);
            Assertions.assertThat(saved.completedAt()).isNotNull();
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            CompleteShoppingListRequest request = CompleteShoppingListRequest.builder()
                    .finalAmount(100.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/complete", UUID.randomUUID())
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
        void givenListWithNoItems_thenReturnBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            CompleteShoppingListRequest request = CompleteShoppingListRequest.builder()
                    .finalAmount(100.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/complete", shoppingListId)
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
        void givenListWithUnpurchasedItems_thenReturnBadRequest() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            CompleteShoppingListRequest request = CompleteShoppingListRequest.builder()
                    .finalAmount(100.0)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/complete", shoppingListId)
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
    }

    @Nested
    class UpdateShoppingList {

        @Test
        void givenExistingList_thenReturnOkWithUpdatedList() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            PatchShoppingListRequest request = PatchShoppingListRequest.builder()
                    .name("Weekly Groceries")
                    .budget(250.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}", shoppingListId)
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
                    .andExpect(jsonPath("$.id").value(shoppingListId.toString()))
                    .andExpect(jsonPath("$.name").value("Weekly Groceries"))
                    .andExpect(jsonPath("$.description").value("Weekly groceries"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.budget").value(250.0))
                    .andExpect(jsonPath("$.user").exists())
                    .andExpect(jsonPath("$.user.firstName").value("John"))
                    .andExpect(jsonPath("$.user.lastName").value("Doe"))
                    .andExpect(jsonPath("$.user.initial").value("JD"))
                    .andExpect(jsonPath("$.updatedBy").exists())
                    .andExpect(jsonPath("$.updatedBy.id").isNotEmpty())
                    .andExpect(jsonPath("$.createdAt").exists())
                    .andExpect(jsonPath("$.updatedAt").exists());
        }

        @Test
        void givenExistingList_thenShouldCreateSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            PatchShoppingListRequest request = PatchShoppingListRequest.builder()
                    .name("Weekly Groceries")
                    .budget(250.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}", shoppingListId)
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

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.SHOPPING_LISTS)
                    .filter(change -> change.getEntityId().equals(shoppingListId))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.UPDATE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            Assertions.assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            Assertions.assertThat(syncChange.userId()).isEqualTo(userId);
            Assertions.assertThat(syncChange.entityType()).isEqualTo(EntityType.SHOPPING_LISTS);
            Assertions.assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.UPDATE);
            Assertions.assertThat(syncChange.payload()).isNotEmpty();
            Assertions.assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenExistingList_thenReturnUpdatedCategoryFields() throws Exception {
            UUID userId = UUID.randomUUID();
            Category shopping = createCategory(userId, "Shopping", TransactionType.EXPENSE, "shopping-cart");

            ShoppingListSummary shoppingListSummary = shoppingListService.createShoppingList(
                    CreateShoppingListCommand.builder()
                            .budget(100.0)
                            .name("Groceries")
                            .categoryId(shopping.id())
                            .description("Weekly groceries")
                            .userId(userId)
                            .build()
            );

            UUID shoppingListId = shoppingListSummary.id();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            PatchShoppingListRequest request = PatchShoppingListRequest.builder()
                    .categoryId(category.id())
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}", shoppingListId)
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
                    .andExpect(jsonPath("$.id").value(shoppingListId.toString()))
                    .andExpect(jsonPath("$.category").exists())
                    .andExpect(jsonPath("$.category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$.category.name").value("Food"))
                    .andExpect(jsonPath("$.category.icon").value("shopping-cart"))
                    .andExpect(jsonPath("$.category.active").value(true))
                    .andExpect(jsonPath("$.category.system").value(false));

            Assertions.assertThat(shoppingListRepository.findCategoryById(shoppingListId))
                    .isPresent()
                    .hasValueSatisfying(cat -> Assertions.assertThat(cat.id()).isEqualTo(category.id()));
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            PatchShoppingListRequest request = PatchShoppingListRequest.builder()
                    .name("Updated")
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}", UUID.randomUUID())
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
        void givenListNotOwnedByUser_thenReturnForbidden() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID unauthorizedUserId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .budget(100.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            PatchShoppingListRequest request = PatchShoppingListRequest.builder()
                    .name("Hacked")
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}", shoppingListId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", unauthorizedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @MethodSource("oversizedUpdateListFieldRequests")
        void givenFieldExceedsMaxLength_thenReturnBadRequest(String label, PatchShoppingListRequest request) throws Exception {
            mockMvc.perform(patch("/api/shopping-lists/{id}", UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", UUID.randomUUID())
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        static Stream<Arguments> oversizedUpdateListFieldRequests() {
            return Stream.of(
                    Arguments.of("name exceeds 64 chars",
                            PatchShoppingListRequest.builder()
                                    .name("a".repeat(65))
                                    .build()),
                    Arguments.of("description exceeds 128 chars",
                            PatchShoppingListRequest.builder()
                                    .description("a".repeat(129))
                                    .build())
            );
        }
    }

    @Nested
    class GetShoppingLists {

        @Test
        void givenExistingListsWithItems_thenReturnListOfSummaries() throws Exception {
            UUID userId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();

            Category category = createCategory(userId, "Food", TransactionType.EXPENSE, "shopping-cart");

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList list1 = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .description("Weekly groceries")
                    .budget(200.0)
                    .category(category)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .updatedByUserId(userId)
                    .build();
            ShoppingList list2 = ShoppingList.builder()
                    .name("Supplies")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .description("Office supplies")
                    .budget(50.0)
                    .category(category)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .updatedByUserId(userId)
                    .build();
            shoppingListRepository.save(list1);
            shoppingListRepository.save(list2);

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(
                            User.builder().id(userId).firstName("John").lastName("Doe").build(),
                            User.builder().id(addedBy).firstName("Jane").lastName("Doe").build()));

            mockMvc.perform(get("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[*].name").value(containsInAnyOrder("Groceries", "Supplies")))
                    .andExpect(jsonPath("$[*].description").value(containsInAnyOrder("Weekly groceries", "Office supplies")))
                    .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$[*].budget").value(containsInAnyOrder(200.0, 50.0)))
                    .andExpect(jsonPath("$[0].category").exists())
                    .andExpect(jsonPath("$[0].category.id").isNotEmpty())
                    .andExpect(jsonPath("$[0].category.name").value("Food"))
                    .andExpect(jsonPath("$[0].category.type").isNotEmpty())
                    .andExpect(jsonPath("$[0].category.icon").value("shopping-cart"))
                    .andExpect(jsonPath("$[0].category.active").value(true))
                    .andExpect(jsonPath("$[0].category.system").value(false))
                    .andExpect(jsonPath("$[0].category.createdAt").exists())
                    .andExpect(jsonPath("$[0].category.updatedAt").exists())
                    .andExpect(jsonPath("$[0].user").exists())
                    .andExpect(jsonPath("$[0].user.id").isNotEmpty())
                    .andExpect(jsonPath("$[0].user.firstName").value("John"))
                    .andExpect(jsonPath("$[0].user.lastName").value("Doe"))
                    .andExpect(jsonPath("$[0].user.initial").value("JD"))
                    .andExpect(jsonPath("$[0].updatedBy").exists())
                    .andExpect(jsonPath("$[0].updatedBy.id").isNotEmpty())
                    .andExpect(jsonPath("$[0].items").isArray())
                    .andExpect(jsonPath("$[1].items").isArray())
                    .andExpect(jsonPath("$[*].items[*].addedBy.id").value(containsInAnyOrder(addedBy.toString())))
                    .andExpect(jsonPath("$[*].items[*].addedBy.firstName").value(containsInAnyOrder("Jane")))
                    .andExpect(jsonPath("$[*].items[*].addedBy.lastName").value(containsInAnyOrder("Doe")))
                    .andExpect(jsonPath("$[*].items[*].addedBy.initial").value(containsInAnyOrder("JD")))
                    .andExpect(jsonPath("$[0].createdAt").exists())
                    .andExpect(jsonPath("$[0].updatedAt").exists());
        }

        @Test
        void givenListsWithoutItems_thenReturnEmptyItemsForAll() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList list1 = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .description("Weekly groceries")
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList list2 = ShoppingList.builder()
                    .name("Supplies")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .description("Office supplies")
                    .budget(50.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            shoppingListRepository.save(list1);
            shoppingListRepository.save(list2);

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(get("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[*].name").value(containsInAnyOrder("Groceries", "Supplies")))
                    .andExpect(jsonPath("$[0].items").isArray())
                    .andExpect(jsonPath("$[0].items.length()").value(0))
                    .andExpect(jsonPath("$[1].items").isArray())
                    .andExpect(jsonPath("$[1].items.length()").value(0));
        }

        @Test
        void givenNoLists_thenReturnEmptyList() throws Exception {
            UUID userId = UUID.randomUUID();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(get("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void givenListSharedWithUser_thenReturnSharedList() throws Exception {
            UUID userIdA = UUID.randomUUID();
            UUID userIdB = UUID.randomUUID();

            Category category = createCategory(userIdA, "Food", TransactionType.EXPENSE, "shopping-cart");

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userIdA)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userIdA)
                    .description("Weekly groceries")
                    .budget(200.0)
                    .category(category)
                    .items(new ArrayList<>(List.of(milk)))
                    .sharedWithUserIds(List.of(userIdB))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList saved = shoppingListRepository.save(shoppingList);
            UUID shoppingListId = saved.id();

            when(userClient.getUsersByIds(List.of(userIdA)))
                    .thenReturn(List.of(
                            User.builder().id(userIdA).firstName("Alice").lastName("Smith").build()));

            mockMvc.perform(get("/api/shopping-lists")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userIdB)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].id").value(shoppingListId.toString()))
                    .andExpect(jsonPath("$[0].name").value("Groceries"))
                    .andExpect(jsonPath("$[0].description").value("Weekly groceries"))
                    .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$[0].budget").value(200.0))
                    .andExpect(jsonPath("$[0].category").exists())
                    .andExpect(jsonPath("$[0].category.id").value(category.id().toString()))
                    .andExpect(jsonPath("$[0].category.name").value("Food"))
                    .andExpect(jsonPath("$[0].user").exists())
                    .andExpect(jsonPath("$[0].user.id").value(userIdA.toString()))
                    .andExpect(jsonPath("$[0].user.firstName").value("Alice"))
                    .andExpect(jsonPath("$[0].user.lastName").value("Smith"))
                    .andExpect(jsonPath("$[0].user.initial").value("AS"))
                    .andExpect(jsonPath("$[0].items").isArray())
                    .andExpect(jsonPath("$[0].items.length()").value(1))
                    .andExpect(jsonPath("$[0].items[0].name").value("Milk"));
        }
    }

    @Nested
    class AddShoppingItem {

        @Test
        void givenExistingList_thenReturnCreatedWithItem() throws Exception {
            UUID userId = UUID.randomUUID();

            // provision a list first by persisting it through the repository; capture the generated id
            var shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", shoppingListId)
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
                    .andExpect(jsonPath("$.items[0].id").isNotEmpty())
                    .andExpect(jsonPath("$.items[0].name").value("Milk"))
                    .andExpect(jsonPath("$.items[0].category").value("Dairy"))
                    .andExpect(jsonPath("$.items[0].quantity").value(2.0))
                    .andExpect(jsonPath("$.items[0].unit").value("liters"))
                    .andExpect(jsonPath("$.items[0].price").value(3.5))
                    .andExpect(jsonPath("$.items[0].purchased").value(false))
                    .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                    .andExpect(jsonPath("$.items[0].notes").value("Whole milk"))
                    .andExpect(jsonPath("$.items[0].addedBy").exists())
                    .andExpect(jsonPath("$.items[0].addedBy.id").isNotEmpty())
                    .andExpect(jsonPath("$.items[0].addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.items[0].addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.items[0].addedBy.initial").value("JD"))
                    .andExpect(jsonPath("$.items[0].createdAt").exists())
                    .andExpect(jsonPath("$.items[0].updatedAt").exists());
        }

        @Test
        void givenExistingListWithItems_thenReturnCreatedWithNewItem() throws Exception {
            UUID userId = UUID.randomUUID();

            // Create a list that already has existing items
            ShoppingItem existingItem = ShoppingItem.builder()
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            var shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(existingItem)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", shoppingListId)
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
                    .andExpect(jsonPath("$.items").isArray())
                    .andExpect(jsonPath("$.items.length()").value(2))
                    .andExpect(jsonPath("$.items[*].name").value(containsInAnyOrder("Bread", "Milk")))
                    .andExpect(jsonPath("$.items[*].category").value(containsInAnyOrder("Bakery", "Dairy")))
                    .andExpect(jsonPath("$.items[*].priority").value(containsInAnyOrder("MEDIUM", "HIGH")));
        }

        @Test
        void givenSharedUserAsAddedBy_shouldSucceed() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();

            var shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .sharedWithUserIds(new ArrayList<>(List.of(sharedUserId)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(
                            User.builder().id(sharedUserId).firstName("Jane").lastName("Doe").build(),
                            User.builder().id(listOwnerId).firstName("John").lastName("Doe").build()
                    ));

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", shoppingListId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", sharedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.items[0].name").value("Milk"))
                    .andExpect(jsonPath("$.items[0].category").value("Dairy"));
        }

        @Test
        void givenWrongUserAsAddedBy_shouldThrowForbiddenException() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();

            var shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", shoppingListId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", wrongUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", UUID.randomUUID())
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

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidFieldRequests")
        void givenInvalidField_thenReturnBadRequest(String label, CreateShoppingItemRequest request) throws Exception {
            mockMvc.perform(post("/api/shopping-lists/{id}/items", UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", UUID.randomUUID())
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        static Stream<Arguments> invalidFieldRequests() {
            return Stream.of(
                    Arguments.of("blank name",
                            CreateShoppingItemRequest.builder()
                                    .name(null)
                                    .category("Dairy")
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("empty name",
                            CreateShoppingItemRequest.builder()
                                    .name("")
                                    .category("Dairy")
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("blank category",
                            CreateShoppingItemRequest.builder()
                                    .name("Milk")
                                    .category(null)
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("empty category",
                            CreateShoppingItemRequest.builder()
                                    .name("Milk")
                                    .category("")
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("name exceeds 128 chars",
                            CreateShoppingItemRequest.builder()
                                    .name("a".repeat(129))
                                    .category("Dairy")
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("category exceeds 128 chars",
                            CreateShoppingItemRequest.builder()
                                    .name("Milk")
                                    .category("a".repeat(129))
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("notes exceeds 128 chars",
                            CreateShoppingItemRequest.builder()
                                    .name("Milk")
                                    .category("Dairy")
                                    .quantity(2.0)
                                    .unit("liters")
                                    .price(3.5)
                                    .notes("a".repeat(129))
                                    .priority(ItemPriority.HIGH)
                                    .build()),
                    Arguments.of("unit exceeds 36 chars",
                            CreateShoppingItemRequest.builder()
                                    .name("Milk")
                                    .category("Dairy")
                                    .quantity(2.0)
                                    .unit("liters".repeat(40))
                                    .price(3.5)
                                    .priority(ItemPriority.HIGH)
                                    .build())
            );
        }

        @Test
        void givenRequestWithExplicitId_thenReturnCreatedWithProvidedId() throws Exception {
            UUID userId = UUID.randomUUID();
            UUID explicitItemId = UUID.randomUUID();

            var shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            CreateShoppingItemRequest request = CreateShoppingItemRequest.builder()
                    .id(explicitItemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .priority(ItemPriority.HIGH)
                    .build();

            mockMvc.perform(post("/api/shopping-lists/{id}/items", shoppingListId)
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
                    .andExpect(jsonPath("$.items[0].id").value(explicitItemId.toString()))
                    .andExpect(jsonPath("$.items[0].name").value("Milk"))
                    .andExpect(jsonPath("$.items[0].category").value("Dairy"))
                    .andExpect(jsonPath("$.items[0].quantity").value(2.0))
                    .andExpect(jsonPath("$.items[0].unit").value("liters"))
                    .andExpect(jsonPath("$.items[0].price").value(3.5))
                    .andExpect(jsonPath("$.items[0].purchased").value(false))
                    .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                    .andExpect(jsonPath("$.items[0].notes").value("Whole milk"))
                    .andExpect(jsonPath("$.items[0].addedBy").exists())
                    .andExpect(jsonPath("$.items[0].addedBy.id").isNotEmpty())
                    .andExpect(jsonPath("$.items[0].addedBy.firstName").value("John"))
                    .andExpect(jsonPath("$.items[0].addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.items[0].addedBy.initial").value("JD"))
                    .andExpect(jsonPath("$.items[0].createdAt").exists())
                    .andExpect(jsonPath("$.items[0].updatedAt").exists());
        }
    }

    @Nested
    class UpdateShoppingItem {

        @Test
        void givenExistingItem_thenReturnOkWithUpdatedItem() throws Exception {
            UUID userId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(
                            User.builder().id(addedBy).firstName("Jane").lastName("Doe").build(),
                            User.builder().id(userId).firstName("John").lastName("Doe").build()
                    ));

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .priority(ItemPriority.MEDIUM)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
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
                    .andExpect(jsonPath("$.items[0].id").value(itemId.toString()))
                    .andExpect(jsonPath("$.items[0].name").value("Milk"))
                    .andExpect(jsonPath("$.items[0].category").value("Dairy"))
                    .andExpect(jsonPath("$.items[0].quantity").value(2.0))
                    .andExpect(jsonPath("$.items[0].unit").value("liters"))
                    .andExpect(jsonPath("$.items[0].price").value(4.0))
                    .andExpect(jsonPath("$.items[0].priority").value("MEDIUM"))
                    .andExpect(jsonPath("$.items[0].notes").value("Whole milk"))
                    .andExpect(jsonPath("$.items[0].addedBy").exists())
                    .andExpect(jsonPath("$.items[0].addedBy.id").value(addedBy.toString()))
                    .andExpect(jsonPath("$.items[0].addedBy.firstName").value("Jane"))
                    .andExpect(jsonPath("$.items[0].addedBy.lastName").value("Doe"))
                    .andExpect(jsonPath("$.items[0].addedBy.initial").value("JD"))
                    .andExpect(jsonPath("$.items[0].purchased").value(false))
                    .andExpect(jsonPath("$.items[0].createdAt").exists())
                    .andExpect(jsonPath("$.items[0].updatedAt").exists());
        }

        @Test
        void givenSharedUser_shouldUpdateAndSucceed() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .sharedWithUserIds(new ArrayList<>(List.of(sharedUserId)))
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(
                            User.builder().id(listOwnerId).firstName("John").lastName("Doe").build(),
                            User.builder().id(sharedUserId).firstName("Jane").lastName("Doe").build()
                    ));

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", sharedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].price").value(4.0));
        }

        @Test
        void givenWrongUser_shouldThrowForbiddenException() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", wrongUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", UUID.randomUUID(), UUID.randomUUID())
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
        void givenNonExistentItem_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, UUID.randomUUID())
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
        void givenPurchasedTrue_thenReturnPurchasedTrue() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .purchased(true)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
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
                    .andExpect(jsonPath("$.items[0].id").value(itemId.toString()))
                    .andExpect(jsonPath("$.items[0].purchased").value(true))
                    .andExpect(jsonPath("$.items[0].name").value("Milk"));
        }

        @Test
        void givenListNotOwnedOrSharedWithUser_thenReturnForbidden() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID unauthorizedUserId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            PatchShoppingItemRequest request = PatchShoppingItemRequest.builder()
                    .price(4.0)
                    .build();

            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", unauthorizedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @MethodSource("oversizedFieldRequests")
        void givenFieldExceedsMaxLength_thenReturnBadRequest(String label, PatchShoppingItemRequest request) throws Exception {
            mockMvc.perform(patch("/api/shopping-lists/{id}/items/{itemId}", UUID.randomUUID(), UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", UUID.randomUUID())
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json")
                            .content(jsonMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        static Stream<Arguments> oversizedFieldRequests() {
            return Stream.of(
                    Arguments.of("name exceeds 128 chars",
                            PatchShoppingItemRequest.builder()
                                    .name("a".repeat(129))
                                    .build()),
                    Arguments.of("category exceeds 128 chars",
                            PatchShoppingItemRequest.builder()
                                    .category("a".repeat(129))
                                    .build()),
                    Arguments.of("notes exceeds 32 chars",
                            PatchShoppingItemRequest.builder()
                                    .notes("a".repeat(33))
                                    .build()),
                    Arguments.of("unit exceeds 36 chars",
                            PatchShoppingItemRequest.builder()
                                    .unit("liters".repeat(40))
                                    .build())
            );
        }
    }

    @Nested
    class DeleteShoppingItem {

        @Test
        void givenExistingItem_thenReturnNoContent() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(delete("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNoContent());

            Assertions.assertThat(shoppingListRepository.findById(shoppingListId).get().items()).isEmpty();
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            mockMvc.perform(delete("/api/shopping-lists/{id}/items/{itemId}", UUID.randomUUID(), UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenNonExistentItem_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            mockMvc.perform(delete("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNotFound());
        }

        @Test
        void givenSharedUser_shouldDeleteAndSucceed() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .sharedWithUserIds(new ArrayList<>(List.of(sharedUserId)))
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            when(userClient.getUsersByIds(List.of(listOwnerId)))
                    .thenReturn(List.of(User.builder().id(listOwnerId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(delete("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", sharedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNoContent());

            Assertions.assertThat(shoppingListRepository.findById(shoppingListId).get().items()).isEmpty();
        }

        @Test
        void givenListNotOwnedOrSharedWithUser_thenReturnForbidden() throws Exception {
            UUID listOwnerId = UUID.randomUUID();
            UUID unauthorizedUserId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(listOwnerId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwnerId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();
            UUID itemId = shoppingListRepository.findById(shoppingListId).get().items().getFirst().id();

            mockMvc.perform(delete("/api/shopping-lists/{id}/items/{itemId}", shoppingListId, itemId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", unauthorizedUserId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isForbidden());

            Assertions.assertThat(shoppingListRepository.findById(shoppingListId).get().items()).hasSize(1);
        }
    }

    @Nested
    class DeleteShoppingList {

        @Test
        void givenExistingListWithItems_thenReturnNoContent() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingItem milk = ShoppingItem.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .priority(ItemPriority.HIGH)
                    .addedBy(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(milk)))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(delete("/api/shopping-lists/{id}", shoppingListId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNoContent());

            Assertions.assertThat(shoppingListRepository.findById(shoppingListId)).isEmpty();
        }

        @Test
        void givenExistingList_thenShouldCreateSyncChangeEntry() throws Exception {
            UUID userId = UUID.randomUUID();

            ShoppingList shoppingList = ShoppingList.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .budget(200.0)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            UUID shoppingListId = shoppingListRepository.save(shoppingList).id();

            when(userClient.getUsersByIds(anyList()))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));

            mockMvc.perform(delete("/api/shopping-lists/{id}", shoppingListId)
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNoContent());

            List<SyncChange> syncChanges = jpaSyncChangeRepository.findAll().stream()
                    .filter(change -> change.getUserId().equals(userId))
                    .filter(change -> change.getEntityType() == EntityType.SHOPPING_LISTS)
                    .filter(change -> change.getEntityId().equals(shoppingListId))
                    .filter(change -> change.getOperation() == SyncChangeOperationType.DELETE)
                    .map(SyncChangeEntity::toModel)
                    .toList();

            Assertions.assertThat(syncChanges).hasSize(1);

            SyncChange syncChange = syncChanges.getFirst();
            Assertions.assertThat(syncChange.userId()).isEqualTo(userId);
            Assertions.assertThat(syncChange.entityType()).isEqualTo(EntityType.SHOPPING_LISTS);
            Assertions.assertThat(syncChange.operation()).isEqualTo(SyncChangeOperationType.DELETE);
            Assertions.assertThat(syncChange.payload()).isNotEmpty();
            Assertions.assertThat(syncChange.createdAt()).isNotNull();
        }

        @Test
        void givenNonExistentList_thenReturnNotFound() throws Exception {
            UUID userId = UUID.randomUUID();

            mockMvc.perform(delete("/api/shopping-lists/{id}", UUID.randomUUID())
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("USER"))
                                    .jwt(jwt -> jwt
                                            .audience(List.of("financial-tracker-test"))
                                            .claim("sub", userId)
                                            .claim("scope", List.of())
                                    ))
                            .contentType("application/json"))
                    .andExpect(status().isNotFound());
        }
    }

    private Category createCategory(UUID userId, String name, TransactionType type, String icon) {
        Category category = Category.builder()
                .id(null)
                .name(name)
                .type(type)
                .icon(icon)
                .userId(userId)
                .active(true)
                .system(false)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        return categoryRepository.save(category);
    }
}
