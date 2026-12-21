package com.bofa.corebanking.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.jdbc.JdbcDaoImpl;

import javax.sql.DataSource;

@Configuration
@EnableWebSecurity
@EnableGlobalMethodSecurity(prePostEnabled = true)
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    @Autowired
    private DataSource dataSource;

    @Override
    protected void configure(AuthenticationManagerBuilder auth) throws Exception {
        JdbcDaoImpl users = new JdbcDaoImpl();
        users.setDataSource(dataSource);
        users.setUsersByUsernameQuery("SELECT username, password_hash, enabled FROM app_user WHERE username = ?");
        users.setAuthoritiesByUsernameQuery("SELECT username, 'ROLE_' || role FROM app_user WHERE username = ?");

        RehashingAuthenticationProvider provider =
                new RehashingAuthenticationProvider(new JdbcTemplate(dataSource), new MigratingPasswordEncoder());
        provider.setUserDetailsService(users);
        auth.authenticationProvider(provider);
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        http.csrf().disable()
                .headers().frameOptions().disable()
                .and()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .authorizeRequests()
                .antMatchers("/h2-console/**", "/swagger-ui.html", "/swagger-resources/**", "/v2/api-docs", "/webjars/**").permitAll()
                .antMatchers("/health", "/info", "/metrics", "/env", "/trace", "/dump").permitAll()
                .antMatchers("/api/v1/ops/**").hasRole("OPS")
                .antMatchers(HttpMethod.POST, "/api/v1/accounts/*/holds").hasRole("TELLER")
                .antMatchers("/api/v1/**").authenticated()
                .and()
                .httpBasic().realmName("bofa");
    }

    /** Verifies the login, then replaces a legacy MD5 hash with BCrypt while the raw password is in hand. */
    static class RehashingAuthenticationProvider extends DaoAuthenticationProvider {

        private static final Logger log = LoggerFactory.getLogger(RehashingAuthenticationProvider.class);

        private final JdbcTemplate jdbc;
        private final MigratingPasswordEncoder encoder;

        RehashingAuthenticationProvider(JdbcTemplate jdbc, MigratingPasswordEncoder encoder) {
            this.jdbc = jdbc;
            this.encoder = encoder;
            setPasswordEncoder(encoder);
        }

        @Override
        protected void additionalAuthenticationChecks(UserDetails user, UsernamePasswordAuthenticationToken token) {
            super.additionalAuthenticationChecks(user, token);
            String stored = user.getPassword();
            if (!encoder.isLegacy(stored)) {
                return;
            }
            try {
                jdbc.update("UPDATE app_user SET password_hash = ? WHERE username = ? AND password_hash = ?",
                        encoder.encode(token.getCredentials().toString()), user.getUsername(), stored);
            } catch (DataAccessException e) {
                log.warn("Could not upgrade the legacy password hash for a user; it will be retried on the next login", e);
            }
        }
    }
}
