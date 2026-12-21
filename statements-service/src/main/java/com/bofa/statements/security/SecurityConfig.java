package com.bofa.statements.security;

import com.bofa.statements.client.CoreBankingClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.client.RestClientException;

/**
 * HTTP Basic against the core-banking user store. This service keeps no users of its own: the caller's
 * credentials are checked by core-banking, which also tells us whether they are a customer (and their CIF).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    @Autowired
    public void configureGlobal(AuthenticationManagerBuilder auth, CoreBankingClient coreBanking) {
        auth.authenticationProvider(new CoreBankingAuthenticationProvider(coreBanking));
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        http.csrf().disable()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .authorizeRequests()
                .antMatchers("/health").permitAll()
                .anyRequest().authenticated()
                .and()
                .httpBasic().realmName("bofa");
    }

    static class CoreBankingAuthenticationProvider implements AuthenticationProvider {

        private final CoreBankingClient coreBanking;

        CoreBankingAuthenticationProvider(CoreBankingClient coreBanking) {
            this.coreBanking = coreBanking;
        }

        @Override
        public Authentication authenticate(Authentication authentication) {
            String username = authentication.getName();
            Object password = authentication.getCredentials();
            if (username == null || username.isEmpty() || password == null) {
                throw new BadCredentialsException("Bad credentials");
            }
            StatementCaller caller;
            try {
                caller = coreBanking.resolveCaller(username, password.toString());
            } catch (RestClientException e) {
                throw new AuthenticationServiceException("core-banking could not verify the caller", e);
            }
            if (caller == null) {
                throw new BadCredentialsException("Bad credentials");
            }
            return new UsernamePasswordAuthenticationToken(caller, null,
                    AuthorityUtils.createAuthorityList(caller.isCustomer() ? "ROLE_CUSTOMER" : "ROLE_STAFF"));
        }

        @Override
        public boolean supports(Class<?> authentication) {
            return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
        }
    }
}
