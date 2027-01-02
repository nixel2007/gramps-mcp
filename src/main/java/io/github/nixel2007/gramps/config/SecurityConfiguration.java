package io.github.nixel2007.gramps.config;

import java.util.function.Consumer;

import io.github.nixel2007.gramps.account.GrampsAccounts;
import io.github.nixel2007.gramps.account.GrampsSignIn;
import io.github.nixel2007.gramps.agent.AgentConnections;
import io.github.nixel2007.gramps.agent.AgentRefreshTokens;
import io.github.nixel2007.gramps.agent.AgentRequestConverter;
import io.github.nixel2007.gramps.agent.Agents;
import jakarta.servlet.DispatcherType;
import org.springaicommunity.mcp.security.authorizationserver.config.LocalhostWildcardPortValidator;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationServerMetadata;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import static org.springaicommunity.mcp.security.authorizationserver.config.McpAuthorizationServerConfigurer.mcpAuthorizationServer;
import static org.springaicommunity.mcp.security.server.config.McpServerOAuth2Configurer.mcpServerOAuth2;
import static org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_SCOPE_VALIDATOR;

/**
 * The authorization server and the MCP server it protects live in one application. People
 * sign in with their Gramps Web accounts. Any agent may ask to connect, and the signed-in
 * person decides.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	private static final String CONNECT = "/connect";

	private static final String UPLOAD = "/upload/*";

	private static final String DOWNLOAD = "/download/*";

	@Bean
	SessionRegistry sessionRegistry() {
		return new SessionRegistryImpl();
	}

	/**
	 * Tells the registry which sessions no longer exist.
	 */
	@Bean
	HttpSessionEventPublisher sessionEvents() {
		return new HttpSessionEventPublisher();
	}

	@Bean
	BrowserSessions browserSessions(SessionRegistry registry) {
		return new BrowserSessions(registry);
	}

	@Bean
	@Order(1)
	SecurityFilterChain authorizationServer(HttpSecurity http, RegisteredClientRepository agents,
			OAuth2AuthorizationService authorizations, BrowserSessions browsers) {
		// Not a bean, or Spring would use it for all tokens and all sign-ins
		AgentRefreshTokens refreshTokens = new AgentRefreshTokens(agents, authorizations);
		// An agent on the computer listens on a different port every time
		Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> requestValidator = new LocalhostWildcardPortValidator()
			.andThen(DEFAULT_SCOPE_VALIDATOR);
		return http.authorizeHttpRequests((requests) -> requests.anyRequest().authenticated())
			.with(mcpAuthorizationServer(), (mcp) -> {
				mcp.dynamicClientRegistration(false);
				mcp.authorizationCodeRequestValidator(requestValidator);
				mcp.authorizationServer((server) -> {
					http.securityMatcher(server.getEndpointsMatcher());
					// The library issues refresh tokens only to clients with a secret
					server.tokenGenerator(new DelegatingOAuth2TokenGenerator(
							http.getSharedObject(OAuth2TokenGenerator.class), refreshTokens));
					server.clientAuthentication((clients) -> clients.authenticationConverter(refreshTokens)
						.authenticationProvider(refreshTokens));
					server.authorizationEndpoint((endpoint) -> endpoint.consentPage(CONNECT)
						.authorizationRequestConverter(new AgentRequestConverter())
						// Spring checks a request twice, and the library sets only the second check
						.authorizationCodeRequestAuthenticationValidator(requestValidator));
					server.authorizationServerMetadataEndpoint((endpoint) -> endpoint
						.authorizationServerMetadataCustomizer(SecurityConfiguration::describeForAgents));
				});
			})
			.exceptionHandling((exceptions) -> exceptions.defaultAuthenticationEntryPointFor(
					new LoginUrlAuthenticationEntryPoint(PagesConfiguration.LOGIN),
					new MediaTypeRequestMatcher(MediaType.TEXT_HTML)))
			.sessionManagement(browsers::watch)
			.build();
	}

	/**
	 * Agents choose how to introduce themselves by these fields. Spring lists methods that
	 * no client can use here and leaves out the only one that works.
	 */
	private static void describeForAgents(OAuth2AuthorizationServerMetadata.Builder metadata) {
		metadata.claim("client_id_metadata_document_supported", true)
			.scope(Agents.SCOPE)
			.tokenEndpointAuthenticationMethods((methods) -> {
				methods.clear();
				methods.add(ClientAuthenticationMethod.NONE.getValue());
			})
			.grantTypes((types) -> {
				types.clear();
				types.add(AuthorizationGrantType.AUTHORIZATION_CODE.getValue());
				types.add(AuthorizationGrantType.REFRESH_TOKEN.getValue());
			});
	}

	/**
	 * Agents send a token in a header and have no cookies, so no other site can make a
	 * request on their behalf. To send or take a file they need no token either, because the
	 * address itself is a secret.
	 */
	@Bean
	@Order(2)
	SecurityFilterChain mcpServer(HttpSecurity http, JwtDecoder jwtDecoder, AppProperties properties,
			AgentConnections connections) {
		return http.securityMatcher("/mcp", "/mcp/**", "/.well-known/oauth-protected-resource/**", UPLOAD, DOWNLOAD)
			.authorizeHttpRequests((requests) -> requests.requestMatchers(UPLOAD, DOWNLOAD)
				.permitAll()
				.anyRequest()
				.authenticated())
			.with(mcpServerOAuth2(), (mcp) -> {
				mcp.authorizationServer(properties.publicUrl());
				mcp.protectedResourceMetadataCustomizer(
						(metadata) -> metadata.authorizationServer(properties.publicUrl())
							.resourceName("Gramps")
							.scope(Agents.SCOPE));
				mcp.jwtDecoder(connections.onlyConnected(jwtDecoder));
				mcp.validateAudienceClaim(true);
			})
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.build();
	}

	@Bean
	@Order(3)
	SecurityFilterChain pages(HttpSecurity http, GrampsAccounts accounts, BrowserSessions browsers) {
		return http
			.formLogin((login) -> login.loginPage(PagesConfiguration.LOGIN)
				// Only for those who came straight to the sign-in page
				.defaultSuccessUrl("/")
				.failureHandler((request, response, failure) -> response
					.sendRedirect(PagesConfiguration.LOGIN + ((failure instanceof AuthenticationServiceException)
							? "?unavailable" : "?error"))))
			// Not a bean, or Spring would let the password in at other addresses too
			.authenticationManager(new ProviderManager(new GrampsSignIn(accounts)))
			.authorizeHttpRequests((requests) -> requests
				// Otherwise a refusal turns into a sign-in
				.dispatcherTypeMatchers(DispatcherType.ERROR)
				.permitAll()
				.requestMatchers("/actuator/health", "/icon.svg", PagesConfiguration.LOGIN)
				.permitAll()
				.anyRequest()
				.authenticated())
			.sessionManagement(browsers::watch)
			.headers((headers) -> headers.referrerPolicy((referrer) -> referrer.policy(ReferrerPolicy.NO_REFERRER)))
			.build();
	}

}
