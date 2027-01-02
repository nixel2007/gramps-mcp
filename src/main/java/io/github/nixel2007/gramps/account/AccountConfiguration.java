package io.github.nixel2007.gramps.account;

import java.time.Duration;

import io.github.nixel2007.gramps.store.SecretStore;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration(proxyBeanMethods = false)
class AccountConfiguration {

	private static final Duration PATIENCE = Duration.ofSeconds(10);

	@Bean
	GrampsAccounts grampsAccounts(HttpServiceProxyFactory grampsHttp, SecretStore secrets,
			ApplicationEventPublisher events, TransactionOperations transaction) {
		return new GrampsAccounts(grampsHttp.createClient(TokenApi.class), secrets, events, transaction,
				PATIENCE);
	}

	@Bean
	CurrentAccount currentAccount(GrampsAccounts accounts) {
		return new CurrentAccount(accounts);
	}

}
