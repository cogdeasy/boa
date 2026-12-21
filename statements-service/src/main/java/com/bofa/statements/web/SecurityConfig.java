package com.bofa.statements.web;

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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.client.RestClientException;

import java.util.Collections;

/**
 * Every statement request needs the caller's own HTTP Basic credentials. They are verified against
 * core-banking, which owns the user store; this service keeps no passwords.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    static final GrantedAuthority STAFF = new SimpleGrantedAuthority("ROLE_STAFF");
    static final GrantedAuthority CUSTOMER = new SimpleGrantedAuthority("ROLE_CUSTOMER");

    @Autowired
    private CoreBankingClient coreBanking;

    @Override
    protected void configure(AuthenticationManagerBuilder auth) {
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

    /** Authenticates by replaying the caller's credentials to core-banking; the CIF is kept in the token details. */
    static class CoreBankingAuthenticationProvider implements AuthenticationProvider {

        private final CoreBankingClient coreBanking;

        CoreBankingAuthenticationProvider(CoreBankingClient coreBanking) {
            this.coreBanking = coreBanking;
        }

        @Override
        public Authentication authenticate(Authentication authentication) {
            String username = authentication.getName();
            Object credentials = authentication.getCredentials();
            if (username == null || username.isEmpty() || credentials == null) {
                throw new BadCredentialsException("Bad credentials");
            }
            String caller;
            try {
                caller = coreBanking.resolveCaller(username, credentials.toString());
            } catch (RestClientException e) {
                throw new AuthenticationServiceException("core-banking unavailable", e);
            }
            if (caller == null) {
                throw new BadCredentialsException("Bad credentials");
            }
            boolean staff = CoreBankingClient.STAFF.equals(caller);
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                    username, null, Collections.singletonList(staff ? STAFF : CUSTOMER));
            token.setDetails(staff ? null : caller);
            return token;
        }

        @Override
        public boolean supports(Class<?> authentication) {
            return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
        }
    }
}
