package com.example.multitenancy;

import com.example.multitenancy.exception.TenantHeaderMissingException;
import com.example.multitenancy.exception.TenantNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

public class TenantInterceptor implements HandlerInterceptor {

    private static final String TENANT_HEADER = "X-Tenant-ID";
    private final Set<String> configuredTenants;

    public TenantInterceptor(Set<String> configuredTenants) {
        this.configuredTenants = configuredTenants;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String requestURI = request.getRequestURI();
        if (requestURI.startsWith("/actuator") || requestURI.equals("/error")) {
            return true;
        }

        String tenantId = request.getHeader(TENANT_HEADER);

        if (tenantId == null || tenantId.trim().isEmpty()) {
            throw new TenantHeaderMissingException("X-Tenant-ID header is missing");
        }

        if (!configuredTenants.contains(tenantId)) {
            throw new TenantNotFoundException("Tenant not found: " + tenantId);
        }

        TenantContext.setCurrentTenant(tenantId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        TenantContext.clear();
    }
}
