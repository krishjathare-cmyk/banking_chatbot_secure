package com.restApi.bankApp.config;

import com.restApi.bankApp.banking.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;

@Configuration @EnableMethodSecurity
public class SecurityConfig {
    @Bean public Clock bankClock() { return Clock.systemUTC(); }
    @Bean public BCryptPasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionService sessions, RateLimits limits,
        @Value("${app.cors.allowed-origins}") String allowedOrigins) throws Exception {
        CorsConfiguration cors=new CorsConfiguration();
        cors.setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::trim).filter(s->!s.isBlank()).toList());
        cors.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type","Authorization","Idempotency-Key","X-Request-ID"));
        cors.setExposedHeaders(List.of("X-Request-ID","Retry-After")); cors.setAllowCredentials(false); cors.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/**",cors);
        return http.cors(c->c.configurationSource(source))
            // Authentication uses an explicit Authorization header, never ambient browser cookies.
            .csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c->c.disable()).formLogin(c->c.disable()).httpBasic(c->c.disable()).logout(c->c.disable())
            .authorizeHttpRequests(a->a
                .requestMatchers(HttpMethod.GET,"/api/health","/api/products","/api/products/*","/api/openapi","/api/openapi/**").permitAll()
                .requestMatchers(HttpMethod.POST,"/api/auth/login","/api/auth/register").permitAll()
                .requestMatchers("/api/**").authenticated().anyRequest().denyAll())
            .exceptionHandling(e->e
                .authenticationEntryPoint((req,res,ex)->error(res,401,"Sign in to continue."))
                .accessDeniedHandler((req,res,ex)->error(res,403,"Access denied.")))
            .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                .referrerPolicy(r->r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
                    throws ServletException,IOException {
                    String supplied=request.getHeader("X-Request-ID");
                    String requestId=supplied!=null && supplied.matches("[A-Za-z0-9-]{1,64}")?supplied:UUID.randomUUID().toString();
                    response.setHeader("X-Request-ID",requestId);
                    String ip=request.getRemoteAddr(); // Untrusted forwarding headers never choose an identity/rate bucket.
                    boolean authAttempt=request.getMethod().equals("POST")
                        && (request.getRequestURI().equals("/api/auth/login") || request.getRequestURI().equals("/api/auth/register"));
                    if(!limits.allow("ingress:"+ip,1200) || (authAttempt && !limits.allow("ip:"+ip+":auth",30))) {
                        response.setHeader("Retry-After","60"); error(response,429,"Too many requests. Try again in a minute."); return;
                    }
                    String header=request.getHeader("Authorization");
                    if(header!=null) {
                        if(!header.startsWith("Bearer ")) { error(response,401,"A valid Bearer session is required."); return; }
                        Optional<BankPrincipal> principal=sessions.authenticate(header.substring(7));
                        if(principal.isEmpty()) { error(response,401,"Session expired or invalid. Sign in again."); return; }
                        BankPrincipal p=principal.get();
                        if(!limits.allow("customer:"+p.userId(),240)) { response.setHeader("Retry-After","60"); error(response,429,"Too many requests. Try again in a minute."); return; }
                        SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(p,null,List.of(new SimpleGrantedAuthority("ROLE_"+p.role()))));
                    }
                    HttpServletRequest bounded=request;
                    if(!List.of("GET","HEAD","OPTIONS").contains(request.getMethod())) {
                        byte[] body=request.getInputStream().readNBytes(16385);
                        if(body.length>16384) { error(response,413,"Request body exceeds 16 KB."); return; }
                        bounded=new HttpServletRequestWrapper(request) {
                            @Override public ServletInputStream getInputStream() {
                                ByteArrayInputStream input=new ByteArrayInputStream(body);
                                return new ServletInputStream() {
                                    @Override public int read() { return input.read(); }
                                    @Override public boolean isFinished() { return input.available()==0; }
                                    @Override public boolean isReady() { return true; }
                                    @Override public void setReadListener(ReadListener listener) { throw new IllegalStateException("Synchronous requests only."); }
                                };
                            }
                            @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8)); }
                        };
                    }
                    chain.doFilter(bounded,response);
                }
            },UsernamePasswordAuthenticationFilter.class).build();
    }
    private static void error(HttpServletResponse response,int status,String message) throws IOException {
        response.setStatus(status); response.setContentType("application/json"); response.setHeader("Cache-Control","no-store");
        if(status==401) response.setHeader("WWW-Authenticate","Bearer");
        response.getWriter().write("{\"status\":"+status+",\"message\":\""+message+"\"}");
    }
}
