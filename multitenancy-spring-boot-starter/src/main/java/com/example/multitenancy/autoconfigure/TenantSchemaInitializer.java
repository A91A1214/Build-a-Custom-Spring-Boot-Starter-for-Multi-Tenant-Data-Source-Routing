package com.example.multitenancy.autoconfigure;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import org.springframework.beans.factory.ObjectProvider;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Initializes the JPA schema (tables) for every configured tenant DataSource.
 *
 * <p>Without this, Hibernate's {@code ddl-auto} only runs against the <em>default</em>
 * DataSource because {@code TenantContext} is empty at {@link EntityManagerFactory}
 * creation time, causing {@link com.example.multitenancy.TenantAwareRoutingDataSource}
 * to fall back to its default target. All non-default tenants are left with an empty
 * schema and every request to them results in a 500 error.</p>
 *
 * <p>This bean listens for {@link ApplicationReadyEvent} (which fires synchronously
 * before any test or external request is served) and creates a short-lived, per-tenant
 * {@link EntityManagerFactory} for the sole purpose of applying DDL. The factory is
 * destroyed immediately afterwards; the underlying HikariCP pool is <em>not</em> closed.</p>
 */
public class TenantSchemaInitializer {

    private static final Logger log = LoggerFactory.getLogger(TenantSchemaInitializer.class);

    private final Map<String, DataSource> tenantDataSources;
    private final ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider;
    private final String ddlAuto;

    public TenantSchemaInitializer(
            @org.springframework.beans.factory.annotation.Qualifier("tenantDataSources") Map<String, DataSource> tenantDataSources,
            ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider,
            String ddlAuto) {
        this.tenantDataSources = tenantDataSources;
        this.entityManagerFactoryProvider = entityManagerFactoryProvider;
        this.ddlAuto = ddlAuto;
    }

    /**
     * Triggered once the application context is fully started.
     * Iterates all tenant DataSources and applies Hibernate DDL to each.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void initializeSchemas() {
        EntityManagerFactory entityManagerFactory = entityManagerFactoryProvider.getIfAvailable();
        if (entityManagerFactory == null) {
            log.debug("No EntityManagerFactory present; skipping tenant schema initialization");
            return;
        }
        if (ddlAuto == null || "none".equalsIgnoreCase(ddlAuto) || "validate".equalsIgnoreCase(ddlAuto)) {
            log.debug("ddl-auto={} – skipping tenant schema initialization", ddlAuto);
            return;
        }

        // Collect entity class names from the existing (primary) EMF's metamodel.
        // These are the same entities that the routing DataSource serves.
        Set<String> entityClassNames = entityManagerFactory.getMetamodel()
                .getEntities()
                .stream()
                .map(EntityType::getJavaType)
                .map(Class::getName)
                .collect(Collectors.toSet());

        if (entityClassNames.isEmpty()) {
            log.warn("No JPA entities found in metamodel; skipping tenant schema initialization");
            return;
        }

        log.info("Applying ddl-auto='{}' to {} tenant datasource(s): {}",
                ddlAuto, tenantDataSources.size(), tenantDataSources.keySet());

        for (Map.Entry<String, DataSource> entry : tenantDataSources.entrySet()) {
            try {
                initializeTenantSchema(entry.getKey(), entry.getValue(), entityClassNames);
            } catch (Exception e) {
                log.warn("Schema initialization failed for tenant '{}': {}", entry.getKey(), e.getMessage(), e);
            }
        }
    }

    /**
     * Creates a temporary, short-lived {@link LocalContainerEntityManagerFactoryBean}
     * for the given tenant DataSource, triggers DDL via {@code afterPropertiesSet()},
     * then immediately destroys it.
     *
     * <p>Hibernate's {@code DatasourceConnectionProviderImpl} treats the DataSource as
     * externally managed; closing the EMF does <em>not</em> close the HikariCP pool.</p>
     */
    private void initializeTenantSchema(String tenantId, DataSource dataSource,
                                         Set<String> entityClassNames) {
        log.debug("Initializing schema for tenant '{}'", tenantId);

        LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        // Give each temporary persistence unit a unique name to avoid conflicts.
        factory.setPersistenceUnitName("schema-init-" + tenantId);
        // Disable classpath scanning; entity classes are added explicitly below.
        factory.setPackagesToScan(new String[0]);
        factory.setPersistenceUnitPostProcessors(pui -> {
            entityClassNames.forEach(pui::addManagedClassName);
            // Only the explicitly listed classes are used (no auto-scan fallback).
            pui.setExcludeUnlistedClasses(true);
        });

        Map<String, Object> jpaProps = new HashMap<>();
        jpaProps.put("hibernate.hbm2ddl.auto", ddlAuto);
        jpaProps.put("hibernate.show_sql", "false");
        jpaProps.put("hibernate.format_sql", "false");
        factory.setJpaPropertyMap(jpaProps);

        try {
            // afterPropertiesSet() creates the EMF → Hibernate detects the DB dialect
            // via JDBC metadata and applies ddl-auto against the tenant's DataSource.
            factory.afterPropertiesSet();
            log.info("Schema ready for tenant '{}'", tenantId);
        } finally {
            // Always destroy the temporary EMF; this closes Hibernate's SessionFactory
            // but leaves the externally-managed HikariCP DataSource untouched.
            factory.destroy();
        }
    }
}
