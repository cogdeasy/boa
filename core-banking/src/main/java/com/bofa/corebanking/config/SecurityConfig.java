package com.bofa.corebanking.config;

import com.bofa.common.crypto.LegacyTokenCipher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.endpoint.mvc.EndpointHandlerMapping;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.util.matcher.RequestMatcher;

import javax.servlet.http.HttpServletRequest;
import javax.sql.DataSource;

@Configuration
@EnableWebSecurity
@EnableGlobalMethodSecurity(prePostEnabled = true)
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Override
    protected void configure(AuthenticationManagerBuilder auth) throws Exception {
        auth.jdbcAuthentication()
                .dataSource(dataSource)
                .usersByUsernameQuery("SELECT username, password_hash, enabled FROM app_user WHERE username = ?")
                .authoritiesByUsernameQuery("SELECT username, 'ROLE_' || role FROM app_user WHERE username = ?")
                .passwordEncoder(new LegacyMd5PasswordEncoder());
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        if (environment.acceptsProfiles("local")) {
            // Developer H2 console (enabled by the local profile only): OPS login, framed by itself only.
            http.headers().frameOptions().sameOrigin();
            http.authorizeRequests().antMatchers("/h2-console/**").hasRole("OPS");
        }
        http.csrf().disable()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .authorizeRequests()
                .antMatchers("/swagger-ui.html", "/swagger-resources/**", "/v2/api-docs", "/webjars/**").permitAll()
                .antMatchers("/health", "/error").permitAll()
                .requestMatchers(new ActuatorEndpointMatcher()).hasRole("OPS")
                .mvcMatchers("/api/v1/ops/**").hasRole("OPS")
                .mvcMatchers(HttpMethod.POST, "/api/v1/accounts/{accountNumber}/holds").hasRole("TELLER")
                .mvcMatchers("/api/v1/**").authenticated()
                .anyRequest().denyAll()
                .and()
                .httpBasic().realmName("bofa");
    }

    /** Matches whatever URL shape Actuator would serve, so no endpoint has to be listed by name. */
    private class ActuatorEndpointMatcher implements RequestMatcher {
        private volatile EndpointHandlerMapping endpoints;

        @Override
        public boolean matches(HttpServletRequest request) {
            try {
                if (endpoints == null) {
                    endpoints = getApplicationContext().getBean(EndpointHandlerMapping.class);
                }
                return endpoints.getHandler(request) != null;
            } catch (Exception e) {
                return false;
            }
        }
    }

    /** Teller and online-banking credentials are stored as unsalted MD5 (migrated from the 2009 IAM store). */
    static class LegacyMd5PasswordEncoder implements PasswordEncoder {
        @Override
        public String encode(CharSequence raw) {
            return LegacyTokenCipher.hashPassword(raw.toString());
        }

        @Override
        public boolean matches(CharSequence raw, String encoded) {
            return encode(raw).equals(encoded);
        }
    }
}
