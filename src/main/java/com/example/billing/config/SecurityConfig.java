package com.example.billing.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
//        http
//                .authorizeHttpRequests(auth -> auth
//                        .requestMatchers("/", "/order-form", "/css/**").permitAll() // public URLs
//                        .requestMatchers("/customers/new", "/customers/save").authenticated() // protect these
//                        .anyRequest().authenticated()
//                )
//                .formLogin(form -> form
//                        .loginPage("/login")
//                        .defaultSuccessUrl("/", false) // fallback default
//                        .permitAll()
//                )
//                .logout(logout -> logout
//                        .logoutUrl("/logout")
//                        .logoutSuccessUrl("/")
//                        .invalidateHttpSession(true)
//                        .deleteCookies("JSESSIONID")
//                        .permitAll()
//                )
//                .sessionManagement(session -> session
//                        .invalidSessionUrl("/login?session=expired")
//                        .maximumSessions(1)
//                        .expiredUrl("/login?session=expired")
//                );
//        http
//                .authorizeHttpRequests(auth -> auth
//                        .anyRequest().permitAll()
//                )
//                .csrf(c srf -> csrf.disable())
//                .headers(headers -> headers
//                        .frameOptions(frame -> frame.disable()) // ✅ New way to disable frame options
//                );
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/particulars","/customer-sales","/particular-sales","/particulars/update","/items/new","/customers/new","/particulars/update")
                        .authenticated() // Protect these routes, require authentication
                        .anyRequest().permitAll() // Allow all other routes without authentication
                )
                .formLogin(form -> form
                        .loginPage("/login")  // Specify the login page
                        .permitAll()  // Allow anyone to access the login page
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/"))
                .csrf(csrf -> csrf.disable()) // If needed, disable CSRF protection for non-browser clients
                .headers(headers -> headers
                        .frameOptions(frame -> frame.disable()) // Disable frame options if required
                );
        return http.build();
    }

    @Bean
    public InMemoryUserDetailsManager userDetailsService(PasswordEncoder passwordEncoder) {
        UserDetails user = User.withUsername("maneet")
                .password(passwordEncoder.encode("dubai"))  // password is "password"
                .roles("USER")
                .build();
        return new InMemoryUserDetailsManager(user);
    }
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}