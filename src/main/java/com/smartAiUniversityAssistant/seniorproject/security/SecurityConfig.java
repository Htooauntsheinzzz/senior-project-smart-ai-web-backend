package com.smartAiUniversityAssistant.seniorproject.security;

import com.smartAiUniversityAssistant.seniorproject.config.AuthenticationProperties;
import com.smartAiUniversityAssistant.seniorproject.exception.ApiErrorWriter;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.reflect.Method;
import java.util.List;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.*;

@Configuration(proxyBeanMethods=false) @EnableMethodSecurity
public class SecurityConfig {
    @Bean public SecurityFilterChain securityFilterChain(HttpSecurity http,JwtAuthenticationConverter converter,
            RestAuthenticationEntryPoint entry,RestAccessDeniedHandler denied,AuthenticationThrottle throttle,
            AuthenticationProperties properties,ApiErrorWriter errors,MeterRegistry metrics,PasswordChangeAuthorizationManager restricted) throws Exception {
        var resolver=new DefaultBearerTokenResolver();
        http.csrf(c -> c.disable()).cors(org.springframework.security.config.Customizer.withDefaults())
                .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(c -> c.disable()).httpBasic(c -> c.disable()).logout(c -> c.disable()).requestCache(c -> c.disable())
                .exceptionHandling(c -> c.authenticationEntryPoint(entry).accessDeniedHandler(denied))
                .oauth2ResourceServer(c -> c.authenticationEntryPoint(entry).accessDeniedHandler(denied)
                        .bearerTokenResolver(req -> isPublic(req.getMethod(),req.getRequestURI().substring(req.getContextPath().length()))?null:resolver.resolve(req))
                        .jwt(j -> j.jwtAuthenticationConverter(converter)))
                .authorizeHttpRequests(c -> c
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/auth/login","/api/v1/admin/auth/refresh").permitAll()
                        // Spec file 61: Admin self-registration (form, email verification) and Google sign-in.
                        .requestMatchers(HttpMethod.POST,ADMIN_REGISTRATION_PUBLIC).permitAll()
                        .requestMatchers(HttpMethod.POST,STUDENT_PUBLIC).permitAll()
                        .requestMatchers(HttpMethod.GET,"/actuator/health/liveness","/actuator/health/readiness").permitAll()
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/auth/me").access((auth,context) -> admin(auth.get()))
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/auth/logout","/api/v1/admin/auth/change-password")
                                .access((auth,context) -> admin(auth.get()))
                        // A student who must change their password may still read /me, change it, and sign out.
                        .requestMatchers(HttpMethod.GET,"/api/v1/student/auth/me").access((auth,context) -> student(auth.get()))
                        .requestMatchers(HttpMethod.POST,"/api/v1/student/auth/logout","/api/v1/student/auth/change-password")
                                .access((auth,context) -> student(auth.get()))
                        .requestMatchers("/api/v1/student/**").access((auth,context) -> {
                            var current=auth.get();
                            if (current!=null && current.getPrincipal() instanceof AuthenticatedStudent s && s.forcePasswordChange())
                                throw new PasswordChangeRequiredException();
                            return student(current);
                        })
                        // Spec file 63: every admin API is opened by a permission (dynamic roles), not by a fixed role.
                        // GET needs the VIEW or the MANAGE permission of its module; any other method needs MANAGE.
                        // ROLE_SUPER_ADMIN passes every rule. The first matching rule wins.
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/users/*/approve","/api/v1/admin/users/*/reject")
                                .access(permission(restricted,"USER_APPROVE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/users","/api/v1/admin/users/**")
                                .access(permission(restricted,"USER_VIEW","USER_MANAGE","USER_APPROVE"))
                        .requestMatchers("/api/v1/admin/users","/api/v1/admin/users/**").access(permission(restricted,"USER_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/roles","/api/v1/admin/roles/**",
                                "/api/v1/admin/permissions","/api/v1/admin/permissions/**")
                                .access(permission(restricted,"ROLE_VIEW","ROLE_MANAGE"))
                        .requestMatchers("/api/v1/admin/roles","/api/v1/admin/roles/**",
                                "/api/v1/admin/permissions","/api/v1/admin/permissions/**").access(permission(restricted,"ROLE_MANAGE"))
                        // Campus: any campus permission reads; sites and navigation have their own change permission.
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/campus/**")
                                .access(permission(restricted,"CAMPUS_VIEW","CAMPUS_MANAGE","CAMPUS_INFRASTRUCTURE_MANAGE"))
                        .requestMatchers("/api/v1/admin/campus/navigation/**","/api/v1/admin/campus/sites","/api/v1/admin/campus/sites/**")
                                .access(permission(restricted,"CAMPUS_INFRASTRUCTURE_MANAGE"))
                        .requestMatchers("/api/v1/admin/campus/**").access(permission(restricted,"CAMPUS_MANAGE"))
                        // Read-only actions sent with POST.
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/timetable/conflicts/check")
                                .access(permission(restricted,"TIMETABLE_VIEW","TIMETABLE_MANAGE"))
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/knowledge/search")
                                .access(permission(restricted,"KNOWLEDGE_VIEW","KNOWLEDGE_MANAGE"))
                        // Spec file 59: Admin chat, knowledge test, chat history and AI feedback.
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/assistant/chat","/api/v1/admin/assistant/knowledge-test")
                                .access(permission(restricted,"ASSISTANT_USE"))
                        .requestMatchers(HttpMethod.PATCH,"/api/v1/admin/assistant/feedback/*/review")
                                .access(permission(restricted,"ASSISTANT_FEEDBACK_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/assistant/conversations","/api/v1/admin/assistant/conversations/**",
                                "/api/v1/admin/assistant/feedback","/api/v1/admin/assistant/feedback/**")
                                .access(permission(restricted,"ASSISTANT_HISTORY_VIEW","ASSISTANT_FEEDBACK_MANAGE"))
                        // Any other method on an assistant path has no endpoint: a holder of an assistant permission
                        // gets 404 or 405 from Spring MVC, as before spec file 63.
                        .requestMatchers("/api/v1/admin/assistant/**")
                                .access(permission(restricted,"ASSISTANT_USE","ASSISTANT_HISTORY_VIEW","ASSISTANT_FEEDBACK_MANAGE"))
                        // Module APIs: GET with VIEW or MANAGE, every other method with MANAGE.
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/faculties","/api/v1/admin/faculties/**").access(permission(restricted,"FACULTY_VIEW","FACULTY_MANAGE"))
                        .requestMatchers("/api/v1/admin/faculties","/api/v1/admin/faculties/**").access(permission(restricted,"FACULTY_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/departments","/api/v1/admin/departments/**").access(permission(restricted,"DEPARTMENT_VIEW","DEPARTMENT_MANAGE"))
                        .requestMatchers("/api/v1/admin/departments","/api/v1/admin/departments/**").access(permission(restricted,"DEPARTMENT_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/programs","/api/v1/admin/programs/**").access(permission(restricted,"PROGRAM_VIEW","PROGRAM_MANAGE"))
                        .requestMatchers("/api/v1/admin/programs","/api/v1/admin/programs/**").access(permission(restricted,"PROGRAM_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/semesters","/api/v1/admin/semesters/**").access(permission(restricted,"SEMESTER_VIEW","SEMESTER_MANAGE"))
                        .requestMatchers("/api/v1/admin/semesters","/api/v1/admin/semesters/**").access(permission(restricted,"SEMESTER_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/lectures","/api/v1/admin/lectures/**").access(permission(restricted,"LECTURER_VIEW","LECTURER_MANAGE"))
                        .requestMatchers("/api/v1/admin/lectures","/api/v1/admin/lectures/**").access(permission(restricted,"LECTURER_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/courses","/api/v1/admin/courses/**").access(permission(restricted,"COURSE_VIEW","COURSE_MANAGE"))
                        .requestMatchers("/api/v1/admin/courses","/api/v1/admin/courses/**").access(permission(restricted,"COURSE_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/course-sections","/api/v1/admin/course-sections/**").access(permission(restricted,"COURSE_SECTION_VIEW","COURSE_SECTION_MANAGE"))
                        .requestMatchers("/api/v1/admin/course-sections","/api/v1/admin/course-sections/**").access(permission(restricted,"COURSE_SECTION_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/students","/api/v1/admin/students/**").access(permission(restricted,"STUDENT_VIEW","STUDENT_MANAGE"))
                        .requestMatchers("/api/v1/admin/students","/api/v1/admin/students/**").access(permission(restricted,"STUDENT_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/enrollments","/api/v1/admin/enrollments/**").access(permission(restricted,"ENROLLMENT_VIEW","ENROLLMENT_MANAGE"))
                        .requestMatchers("/api/v1/admin/enrollments","/api/v1/admin/enrollments/**").access(permission(restricted,"ENROLLMENT_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/curriculums","/api/v1/admin/curriculums/**").access(permission(restricted,"CURRICULUM_VIEW","CURRICULUM_MANAGE"))
                        .requestMatchers("/api/v1/admin/curriculums","/api/v1/admin/curriculums/**").access(permission(restricted,"CURRICULUM_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/assignments","/api/v1/admin/assignments/**","/api/v1/admin/exams","/api/v1/admin/exams/**").access(permission(restricted,"ACADEMIC_ACTIVITY_VIEW","ACADEMIC_ACTIVITY_MANAGE"))
                        .requestMatchers("/api/v1/admin/assignments","/api/v1/admin/assignments/**","/api/v1/admin/exams","/api/v1/admin/exams/**").access(permission(restricted,"ACADEMIC_ACTIVITY_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/academic","/api/v1/admin/academic/**").access(permission(restricted,"ACADEMIC_RESULT_VIEW","ACADEMIC_RESULT_MANAGE"))
                        .requestMatchers("/api/v1/admin/academic","/api/v1/admin/academic/**").access(permission(restricted,"ACADEMIC_RESULT_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/academic-terms","/api/v1/admin/academic-terms/**","/api/v1/admin/timetable","/api/v1/admin/timetable/**").access(permission(restricted,"TIMETABLE_VIEW","TIMETABLE_MANAGE"))
                        .requestMatchers("/api/v1/admin/academic-terms","/api/v1/admin/academic-terms/**","/api/v1/admin/timetable","/api/v1/admin/timetable/**").access(permission(restricted,"TIMETABLE_MANAGE"))
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/knowledge","/api/v1/admin/knowledge/**").access(permission(restricted,"KNOWLEDGE_VIEW","KNOWLEDGE_MANAGE"))
                        .requestMatchers("/api/v1/admin/knowledge","/api/v1/admin/knowledge/**").access(permission(restricted,"KNOWLEDGE_MANAGE"))
                        .anyRequest().access((auth,context) -> { restricted.requireFull(auth.get()); return new AuthorizationDecision(false); }))
                .addFilterBefore(new AuthenticationRequestFilter(throttle,properties,errors,metrics),SecurityContextHolderFilter.class);
        return http.build();
    }
    private static final String[] STUDENT_PUBLIC={"/api/v1/student/auth/register","/api/v1/student/auth/login","/api/v1/student/auth/refresh"};
    private static final String[] ADMIN_REGISTRATION_PUBLIC={"/api/v1/admin/auth/register","/api/v1/admin/auth/verify-email",
            "/api/v1/admin/auth/resend-verification","/api/v1/admin/auth/google"};
    private boolean isPublic(String method,String path) {
        return method.equals("POST") && (path.equals("/api/v1/admin/auth/login") || path.equals("/api/v1/admin/auth/refresh")
                || java.util.Arrays.asList(ADMIN_REGISTRATION_PUBLIC).contains(path)
                || java.util.Arrays.asList(STUDENT_PUBLIC).contains(path));
    }
    /** Spec file 63: a full session (no pending password change) holding one of the permissions, or a Super Admin. */
    private static org.springframework.security.authorization.AuthorizationManager<
            org.springframework.security.web.access.intercept.RequestAuthorizationContext> permission(
            PasswordChangeAuthorizationManager restricted,String... permissions) {
        var allowed=new java.util.HashSet<>(java.util.List.of(permissions));
        allowed.add("ROLE_SUPER_ADMIN");
        return (auth,context) -> {
            var current=auth.get();
            restricted.requireFull(current);
            return new AuthorizationDecision(current.getAuthorities().stream().anyMatch(a -> allowed.contains(a.getAuthority())));
        };
    }
    private static AuthorizationDecision admin(org.springframework.security.core.Authentication auth) {
        return new AuthorizationDecision(auth!=null && auth.isAuthenticated() && auth.getPrincipal() instanceof AuthenticatedUser);
    }
    private static AuthorizationDecision student(org.springframework.security.core.Authentication auth) {
        return new AuthorizationDecision(auth!=null && auth.isAuthenticated() && auth.getPrincipal() instanceof AuthenticatedStudent
                && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT")));
    }
    private CorsConfigurationSource cors(AuthenticationProperties properties) {
        var c=new CorsConfiguration(); c.setAllowedOrigins(properties.cors().allowedOrigins());
        c.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization","Content-Type"));
        c.setAllowCredentials(false); c.setMaxAge(600L);
        var source=new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/**",c); return source;
    }
    @Bean public org.springframework.web.filter.CorsFilter corsFilter(AuthenticationProperties properties,ApiErrorWriter errors) {
        var filter=new org.springframework.web.filter.CorsFilter(cors(properties));
        var processor=new DefaultCorsProcessor() {
            @Override protected void rejectRequest(org.springframework.http.server.ServerHttpResponse response) {
                response.setStatusCode(org.springframework.http.HttpStatus.FORBIDDEN);
            }
        };
        filter.setCorsProcessor((configuration,request,response) -> {
            boolean allowed=processor.processRequest(configuration,request,response);
            if(!allowed) errors.write(request,response,403,"FORBIDDEN","Origin or CORS request is not allowed.");
            return allowed;
        });
        return filter;
    }
    @Bean public org.springframework.boot.web.servlet.FilterRegistrationBean<org.springframework.web.filter.CorsFilter> corsRegistration(
            org.springframework.web.filter.CorsFilter corsFilter) {
        var registration=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(corsFilter);
        registration.setEnabled(false); return registration;
    }
    // Central restriction also runs before method authorization on future business services.
    @Bean @Role(org.springframework.beans.factory.config.BeanDefinition.ROLE_INFRASTRUCTURE)
    public static Advisor forcedChangeBusinessServiceAdvisor() {
        var pointcut=new StaticMethodMatcherPointcut() {
            @Override public boolean matches(Method method,Class<?> target) {
                String name=target.getPackageName();
                return name.startsWith("com.smartAiUniversityAssistant.seniorproject.feature.") && name.contains(".service")
                        && !name.startsWith("com.smartAiUniversityAssistant.seniorproject.feature.authentication.");
            }
        };
        var advisor=new DefaultPointcutAdvisor(pointcut,(MethodInterceptor) invocation -> {
            new PasswordChangeAuthorizationManager().requireFull(SecurityContextHolder.getContext().getAuthentication());
            return invocation.proceed();
        });
        advisor.setOrder(50); return advisor;
    }
}
