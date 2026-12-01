package com.fabiankevin.app.config;

import com.fabiankevin.app.events.DefaultHouseholdEventPublisher;
import com.fabiankevin.app.events.DefautlUserEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@RequiredArgsConstructor
@Configuration
public class WebsocketEventPublisherConfig {
    private final SimpMessagingTemplate template;

    @Bean
    public DefaultHouseholdEventPublisher householdEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s");
    }

    @Bean
    public DefaultHouseholdEventPublisher transactionEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s/transactions");
    }

    @Bean
    public DefautlUserEventPublisher invitationEventPublisher() {
        return new DefautlUserEventPublisher(template, "/queue/household-invitations");
    }

    @Bean
    public DefautlUserEventPublisher shoppingListEventPublisher() {
        return new DefautlUserEventPublisher(template, "/queue/shopping-lists");
    }

    @Bean
    public DefaultHouseholdEventPublisher budgetEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s/budgets");
    }

    @Bean
    public DefaultHouseholdEventPublisher recurringTransactionEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s/recurring-transactions");
    }

    @Bean
    public DefaultHouseholdEventPublisher accountEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s/accounts");
    }

    @Bean
    public DefaultHouseholdEventPublisher categoryEventPublisher() {
        return new DefaultHouseholdEventPublisher(template, "/topic/households/%s/categories");
    }
}
