
package hu.ettermifoglalas;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                .authorizeHttpRequests(auth -> auth

                        // Vendegoldal es publikus fajlok
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/sikeres-foglalas.html",
                                "/indexstyle.css",
                                "/adminstyle.css",
                                "/logo.png",
                                "/error"
                        ).permitAll()

                        // Vendegoldalhoz szukseges API-k
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/tables",
                                "/api/opening-hours"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/reservations"
                        ).permitAll()

                        // Adatbazis-konzol letiltasa
                        .requestMatchers(
                                "/h2-console",
                                "/h2-console/**"
                        ).denyAll()

                        // Minden mas csak adminnak
                        .anyRequest().hasRole("ADMIN")
                )

                // Bejelentkezes
                .formLogin(form -> form
                        .defaultSuccessUrl("/admin.html", true)
                        .permitAll()
                )

                // Kijelentkezes
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll()
                )

                // A jelenlegi JavaScript API-hivasok kompatibilitasa
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/api/**")
                );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(
            PasswordEncoder passwordEncoder) {

        return new InMemoryUserDetailsManager(
                User.withUsername("admin")
                        .password(passwordEncoder.encode("admin"))
                        .roles("ADMIN")
                        .build()
        );
    }
}