package com.example.multitenancy.autoconfigure;

import com.example.multitenancy.TenantAwareRoutingDataSource;
import com.example.multitenancy.TenantInterceptor;
import com.example.multitenancy.exception.TenantExceptionHandler;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
@ConditionalOnProperty(prefix = "multitenancy", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(MultiTenancyProperties.class)
public class MultiTenancyAutoConfiguration implements WebMvcConfigurer {

    private final TenantInterceptor tenantInterceptor;

    public MultiTenancyAutoConfiguration(TenantInterceptor tenantInterceptor) {
        this.tenantInterceptor = tenantInterceptor;
    }

    @Bean
    public Map<String, DataSource> tenantDataSources(MultiTenancyProperties properties) {
        Map<String, DataSource> dataSources = new HashMap<>();
        for (MultiTenancyProperties.TenantProperties tenant : properties.getTenants()) {
            DataSourceBuilder<?> builder = DataSourceBuilder.create()
                    .url(tenant.getUrl())
                    .username(tenant.getUsername())
                    .password(tenant.getPassword());
            if (tenant.getDriverClassName() != null && !tenant.getDriverClassName().isBlank()) {
                builder.driverClassName(tenant.getDriverClassName());
            }
            dataSources.put(tenant.getId(), builder.build());
        }
        return dataSources;
    }

    @Bean
    @Primary
    public DataSource dataSource(Map<String, DataSource> tenantDataSources, MultiTenancyProperties properties) {
        TenantAwareRoutingDataSource routingDataSource = new TenantAwareRoutingDataSource();
        routingDataSource.setTargetDataSources(new HashMap<>(tenantDataSources));
        if (!properties.getTenants().isEmpty()) {
            routingDataSource.setDefaultTargetDataSource(tenantDataSources.get(properties.getTenants().get(0).getId()));
        }
        routingDataSource.afterPropertiesSet();
        return routingDataSource;
    }

    @Configuration
    public static class InterceptorConfiguration {
        @Bean
        public TenantInterceptor tenantInterceptor(MultiTenancyProperties properties) {
            Set<String> tenantIds = properties.getTenants().stream()
                    .map(MultiTenancyProperties.TenantProperties::getId)
                    .collect(Collectors.toSet());
            return new TenantInterceptor(tenantIds);
        }
    }

    @Bean
    public TenantExceptionHandler tenantExceptionHandler() {
        return new TenantExceptionHandler();
    }

    @Bean
    public TenantSchemaInitializer tenantSchemaInitializer(
            @org.springframework.beans.factory.annotation.Qualifier("tenantDataSources") Map<String, DataSource> tenantDataSources,
            ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider,
            @Value("${spring.jpa.hibernate.ddl-auto:none}") String ddlAuto) {
        return new TenantSchemaInitializer(tenantDataSources, entityManagerFactoryProvider, ddlAuto);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantInterceptor)
                .addPathPatterns("/api/**");
    }
}
