package com.example.demo.health;

import org.springframework.boot.actuate.health.CompositeHealthContributor;
import org.springframework.boot.actuate.jdbc.DataSourceHealthIndicator;
import org.springframework.boot.actuate.health.HealthContributor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

@Configuration
public class TenantDataSourcesHealthIndicator {

    @Bean("datasources")
    public HealthContributor datasources(Map<String, DataSource> tenantDataSources) {
        Map<String, HealthContributor> contributors = new HashMap<>();
        for (Map.Entry<String, DataSource> entry : tenantDataSources.entrySet()) {
            contributors.put(entry.getKey(), new DataSourceHealthIndicator(entry.getValue()));
        }
        return CompositeHealthContributor.fromMap(contributors);
    }
}
