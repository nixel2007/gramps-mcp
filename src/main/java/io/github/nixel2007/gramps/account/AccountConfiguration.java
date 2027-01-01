package io.github.nixel2007.gramps.account;

import io.github.nixel2007.gramps.store.SecretStore;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration(proxyBeanMethods = false)
class AccountConfiguration {

	@Bean
	GrampsAccounts grampsAccounts(HttpServiceProxyFactory grampsHttp, SecretStore secrets,
			ApplicationEventPublisher events, TransactionOperations transaction) {
		return new GrampsAccounts(grampsHttp.createClient(TokenApi.class), secrets, events, transaction);
	}

	@Bean
	CurrentAccount currentAccount(GrampsAccounts accounts) {
		return new CurrentAccount(accounts);
	}

}
