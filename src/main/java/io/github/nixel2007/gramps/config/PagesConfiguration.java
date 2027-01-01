package io.github.nixel2007.gramps.config;

import java.security.Principal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AppProperties.class)
class PagesConfiguration implements WebMvcConfigurer {

	static final String LOGIN = "/login";

	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		registry.addViewController(LOGIN).setViewName("login");
	}

	/**
	 * For a person who opens the server in a browser without an agent.
	 */
	@Controller
	static class HomeController {

		private final AppProperties properties;

		HomeController(AppProperties properties) {
			this.properties = properties;
		}

		@GetMapping("/")
		String home(Principal principal, Model model) {
			model.addAttribute("username", principal.getName());
			model.addAttribute("gramps", this.properties.grampsUrl());
			model.addAttribute("address", this.properties.publicUrl() + "/mcp");
			return "home";
		}

	}

}
