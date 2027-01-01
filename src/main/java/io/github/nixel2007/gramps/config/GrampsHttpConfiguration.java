package io.github.nixel2007.gramps.config;

import java.net.http.HttpClient;
import java.time.Duration;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration(proxyBeanMethods = false)
class GrampsHttpConfiguration {

	/**
	 * Makes clients for the HTTP API of Gramps Web out of annotated interfaces.
	 */
	@Bean
	HttpServiceProxyFactory grampsHttp(AppProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NEVER)
			.connectTimeout(Duration.ofSeconds(10))
			.build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(httpClient);
		requests.setReadTimeout(Duration.ofSeconds(60));
		JsonMapper json = JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
		RestClient client = RestClient.builder()
			.baseUrl(properties.grampsUrl())
			.requestFactory(requests)
			.defaultHeader(HttpHeaders.USER_AGENT, "gramps-mcp (+https://github.com/nixel2007/gramps-mcp)")
			.configureMessageConverters(
					(converters) -> converters.withJsonConverter(new JacksonJsonHttpMessageConverter(json)))
			.build();
		return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(client)).build();
	}

}
