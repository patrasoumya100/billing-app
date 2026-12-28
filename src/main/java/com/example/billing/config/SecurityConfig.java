package com.example.billing.config;

import com.example.billing.licence.Features;
import com.example.billing.model.Screen;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

@Configuration
public class SecurityConfig {

    private static final String OWNER = "ROLE_OWNER";

    /** Users come from the database, through AccessService. */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, Features features) throws Exception {
        http
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(antMatcher("/"), antMatcher("/login"), antMatcher("/first-run"), antMatcher("/images/**"),
                            antMatcher("/css/**"), antMatcher("/js/**"), antMatcher("/error")).permitAll();
                    // reopening a closed day is the owner's alone, so it comes before the screens
                    auth.requestMatchers(antMatcher("/cafe/day-close/reopen"), antMatcher("/snacks/day-close/reopen"))
                            .hasAuthority(OWNER);
                    auth.requestMatchers(antMatcher("/cafe/customers/settings"), antMatcher("/snacks/customers/settings"))
                            .hasAuthority(OWNER);
                    // holidays and salary are the owner's; a role with Attendance only sees the holidays.
                    // Only for sections the shop bought: the others stay closed to everyone, below
                    for (Screen screen : new Screen[]{Screen.FACTORY_ATTENDANCE, Screen.CAFE_ATTENDANCE,
                            Screen.SNACK_ATTENDANCE}) {
                        if (features.has(screen)) {
                            String page = screen.getPage();
                            auth.requestMatchers(antMatcher(HttpMethod.POST, page + "/holidays"),
                                    antMatcher(HttpMethod.POST, page + "/holidays/remove"),
                                    antMatcher(page + "/pay-rules"), antMatcher(page + "/pay-rules/**"),
                                    antMatcher(page + "/salary"),
                                    antMatcher(page + "/salary/**"),
                                    antMatcher(page + "/report/staff-cost"),
                                    antMatcher(page + "/report/staff-cost/**")).hasAuthority(OWNER);
                        }
                    }
                    // the owner opens everything, a role only the screens ticked for it
                    for (Screen screen : Screen.values()) {
                        screen.getPaths().forEach(path -> {
                            // a feature the shop did not buy is closed to everyone, the owner too
                            if (features.has(screen) && screen.isOwnerOnly()) {
                                auth.requestMatchers(antMatcher(path)).hasAuthority(OWNER);
                            } else if (features.has(screen)) {
                                auth.requestMatchers(antMatcher(path)).hasAnyAuthority(OWNER, screen.authority());
                            } else {
                                auth.requestMatchers(antMatcher(path)).denyAll();
                            }
                        });
                    }
                    // a bill opens after ordering as well as from Orders
                    auth.requestMatchers(antMatcher("/view-order-details/**")).hasAnyAuthority(
                            OWNER, Screen.NEW_ORDER.authority(), Screen.CUSTOMER_ORDERS.authority());
                    auth.requestMatchers(antMatcher("/admin")).hasAnyAuthority(OWNER, Screen.CLEAN_UP.authority());
                    // users, the database console and anything not listed above are the owner's alone
                    auth.anyRequest().hasAuthority(OWNER);
                })
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", false)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/"))
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers
                        .frameOptions(frame -> frame.disable())); // the H2 console uses frames
        return http.build();
    }
}
