package com.romrom.auth.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.romrom.auth.dto.SecurityUrls;
import com.romrom.auth.jwt.JwtUtil;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.common.exception.ErrorResponseWriter;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 관리자 전용 JWT 인증 필터
 */
@RequiredArgsConstructor
@Slf4j
public class AdminJwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String uri = request.getRequestURI();
        
        // 로그인/로그아웃 엔드포인트 필터를 건너뜀 (인증 불필요)
        if (SecurityUrls.ADMIN_AUTH_ENDPOINTS.contains(uri)) {
            filterChain.doFilter(request, response);
            return;
        }
        
        // 관리자 경로, Swagger 경로, Actuator 경로가 아니면 다음 필터로
        boolean isSwaggerPath = pathMatcher.match("/docs/**", uri) || pathMatcher.match("/v3/api-docs/**", uri);
        boolean isActuatorPath = uri.startsWith("/actuator/");
        if (!uri.startsWith("/admin") && !uri.startsWith("/api/admin") && !isSwaggerPath && !isActuatorPath) {
            filterChain.doFilter(request, response);
            return;
        }

        // 화이트리스트 경로면 인증 없이 통과
        if (SecurityUrls.AUTH_WHITELIST.stream()
                .anyMatch(pattern -> pathMatcher.match(pattern, uri))) {
            filterChain.doFilter(request, response);
            return;
        }

        log.debug("관리자 페이지 JWT 인증 필터 실행: {}", uri);

        // API 요청인지 페이지 요청인지 구분 (Actuator는 HTML 페이지가 없으므로 항상 API 취급)
        boolean isApiRequest = uri.startsWith("/api/admin") || isActuatorPath ||
                              "XMLHttpRequest".equals(request.getHeader("X-Requested-With")) ||
                              (request.getHeader("Accept") != null &&
                               request.getHeader("Accept").contains("application/json"));

        try {
            String accessToken = null;
            
            // 1. Authorization 헤더에서 accessToken 확인 (API 요청용)
            String bearerToken = request.getHeader("Authorization");
            if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
                accessToken = bearerToken.substring(7).trim();
            }
            
            // 2. 쿠키에서 accessToken 확인 (페이지 요청용)
            if (accessToken == null) {
                jakarta.servlet.http.Cookie[] cookies = request.getCookies();
                if (cookies != null) {
                    for (jakarta.servlet.http.Cookie cookie : cookies) {
                        if ("accessToken".equals(cookie.getName())) {
                            accessToken = cookie.getValue();
                            break;
                        }
                    }
                }
            }
            
            // 토큰 검증
            if (accessToken != null) {
                try {
                    if (!jwtUtil.validateAccessToken(accessToken)) {
                        log.warn("관리자 토큰 유효성 실패");
                        if (!response.isCommitted()) {
                            handleUnauthorized(response, isApiRequest);
                        }
                        return;
                    }
                } catch (ExpiredJwtException eje) {
                    log.warn("관리자 토큰 만료");
                    if (!response.isCommitted()) {
                        handleExpired(response, isApiRequest);
                    }
                    return;
                }
                
                Authentication authentication = jwtUtil.getAuthentication(accessToken);
                
                // 관리자 권한 확인
                boolean isAdmin = authentication.getAuthorities().stream()
                    .anyMatch(auth -> auth.getAuthority().equals("ROLE_ADMIN"));
                
                if (!isAdmin) {
                    log.error("관리자 권한이 없는 토큰: {}", authentication.getName());
                    if (!response.isCommitted()) {
                        handleUnauthorized(response, isApiRequest);
                    }
                    return;
                }
                
                // 인증 정보 설정
                SecurityContextHolder.getContext().setAuthentication(authentication);
                log.debug("관리자 인증 성공: {}", authentication.getName());
            } else {
                // 토큰이 없는 경우
                log.warn("관리자 토큰이 없거나 유효하지 않음");
                if (!response.isCommitted()) {
                    handleUnauthorized(response, isApiRequest);
                }
                return;
            }
        } catch (CustomException customException) {
            // 블랙리스트 등 토큰 거부 > 401
            log.warn("관리자 토큰 거부: {}", customException.getErrorCode());
            if (!response.isCommitted()) {
                handleUnauthorized(response, isApiRequest);
            }
            return;
        } catch (Exception e) {
            log.error("관리자 인증 필터 에러: {}", e.getMessage(), e);
            // 응답이 이미 커밋된 경우 에러 처리를 하지 않음
            if (!response.isCommitted()) {
                handleAuthenticationError(response, isApiRequest);
            }
            return;
        }

        // 인증 성공 (하위 체인 예외는 인증 오류로 바꾸지 않도록 try 밖에서 진행)
        filterChain.doFilter(request, response);
    }

    private void handleUnauthorized(HttpServletResponse response, boolean isApiRequest) throws IOException {
        if (response.isCommitted()) {
            log.warn("응답이 이미 커밋되어 권한 에러 처리를 건너뜁니다.");
            return;
        }
        
        if (isApiRequest) {
            ErrorResponseWriter.writeErrorResponse(response, objectMapper, ErrorCode.INVALID_ACCESS_TOKEN);
        } else {
            response.sendRedirect("/admin/login?error=invalid");
        }
    }

    private void handleExpired(HttpServletResponse response, boolean isApiRequest) throws IOException {
        if (response.isCommitted()) {
            log.warn("응답이 이미 커밋되어 만료 토큰 에러 처리를 건너뜁니다.");
            return;
        }
        
        if (isApiRequest) {
            ErrorResponseWriter.writeErrorResponse(response, objectMapper, ErrorCode.EXPIRED_ACCESS_TOKEN);
        } else {
            response.sendRedirect("/admin/login?error=expired");
        }
    }

    private void handleAuthenticationError(HttpServletResponse response, boolean isApiRequest) throws IOException {
        // 응답이 이미 커밋된 경우 처리하지 않음
        if (response.isCommitted()) {
            log.warn("응답이 이미 커밋되어 에러 처리를 건너뜁니다.");
            return;
        }
        
        if (isApiRequest) {
            ErrorResponseWriter.writeErrorResponse(response, objectMapper, ErrorCode.INTERNAL_SERVER_ERROR);
        } else {
            response.sendRedirect("/admin/login?error=error");
        }
    }

}