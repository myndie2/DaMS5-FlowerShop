package fr.flowershop.cartservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;

/** Custom header forces a preflight; CartService deliberately exposes no CORS policy. */
public final class CartCookieProtectionFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if (path.isEmpty()) {
            path = request.getRequestURI();
        }
        boolean cookieOperation = path.equals("/carts/anonymous")
                || path.startsWith("/carts/anonymous/")
                || path.equals("/carts/me/merge-anonymous");
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        boolean foreignSite = fetchSite != null
                && !Set.of("same-origin", "none").contains(fetchSite);
        if (cookieOperation && !SAFE_METHODS.contains(request.getMethod())
                && (!"flowershop-cart".equals(request.getHeader("X-Requested-With"))
                || foreignSite)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}