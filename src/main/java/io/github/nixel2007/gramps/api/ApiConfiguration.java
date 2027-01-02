package io.github.nixel2007.gramps.api;

import io.github.nixel2007.gramps.account.CurrentAccount;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration(proxyBeanMethods = false)
class ApiConfiguration {

	@Bean
	GrampsTree grampsTree(HttpServiceProxyFactory grampsHttp, CurrentAccount account) {
		return new GrampsTree(grampsHttp.createClient(GrampsApi.class), account);
	}

	@Bean
	GrampsEdits grampsEdits(HttpServiceProxyFactory grampsHttp, CurrentAccount account) {
		return new GrampsEdits(grampsHttp.createClient(GrampsEditApi.class), account);
	}

	@Bean
	GrampsHistory grampsHistory(HttpServiceProxyFactory grampsHttp, CurrentAccount account) {
		return new GrampsHistory(grampsHttp.createClient(GrampsHistoryApi.class), account);
	}

	@Bean
	GrampsFiles grampsFiles(HttpServiceProxyFactory grampsHttp, CurrentAccount account) {
		return new GrampsFiles(grampsHttp.createClient(GrampsFilesApi.class), account);
	}

}
