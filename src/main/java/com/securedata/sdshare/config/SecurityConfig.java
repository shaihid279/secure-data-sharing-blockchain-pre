package com.securedata.sdshare.config;

import com.securedata.sdshare.security.AppAccessDeniedHandler;
import com.securedata.sdshare.security.LoginFailureHandler;
import com.securedata.sdshare.security.LoginSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.expression.WebExpressionAuthorizationManager;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** Used by the mode switch to store the updated authentication in the HTTP session. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, LoginSuccessHandler successHandler,
                                           LoginFailureHandler failureHandler,
                                           AppAccessDeniedHandler deniedHandler) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/login", "/register", "/css/**", "/js/**", "/img/**", "/error").permitAll()
                        .requestMatchers("/api/iot/**").permitAll()
                        // Employees of a company cannot switch modes, approve requests, block users or share files directly.
                        // They send data only through the head of their company.
                        .requestMatchers("/switch-mode")
                        .access(new WebExpressionAuthorizationManager("isAuthenticated() and !hasRole('COMPANY_EMPLOYEE')"))
                        .requestMatchers("/owner/requests/**", "/owner/blocked/**", "/owner/grants/**", "/owner/files/*/share")
                        .access(new WebExpressionAuthorizationManager("hasRole('DATA_OWNER') and !hasRole('COMPANY_EMPLOYEE')"))
                        .requestMatchers("/owner/**").hasRole("DATA_OWNER")
                        .requestMatchers("/user/**").hasRole("AUTHORIZED_USER")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/iot/**"))
                .exceptionHandling(handling -> handling.accessDeniedHandler(deniedHandler))
                .formLogin(form -> form
                        .loginPage("/login")
                        .successHandler(successHandler)
                        .failureHandler(failureHandler)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID"))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
                                        + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER)));
        return http.build();
    }
}