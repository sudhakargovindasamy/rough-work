package com.universaldatabasegateway.database.factory;

import com.universaldatabasegateway.database.connector.DatabaseConnector;
import com.universaldatabasegateway.model.DatabaseType;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Registry holding metadata and JDBC driver availability for all registered DatabaseConnectors.
 */
@Component
public class DatabaseDriverRegistry {

    private static final Logger log = LoggerFactory.getLogger(DatabaseDriverRegistry.class);
    private final Map<DatabaseType, DriverInfo> drivers = new EnumMap<>(DatabaseType.class);

    public DatabaseDriverRegistry(List<DatabaseConnector> connectors) {
        for (DatabaseConnector connector : connectors) {
            DatabaseType type = connector.getDatabaseType();
            boolean available = isDriverClassPresent(connector.getDriverClassName());
            drivers.put(type, new DriverInfo(type, connector.getDriverClassName(), available));
        }
    }

    @PostConstruct
    void logRegisteredDrivers() {
        drivers.values().forEach(info ->
                log.info("Registered DB driver: {} ({}) available={}",
                        info.type(), info.driverClassName(), info.available()));
    }

    public Map<DatabaseType, DriverInfo> getAllDrivers() {
        return Collections.unmodifiableMap(drivers);
    }

    public boolean isDriverAvailable(DatabaseType type) {
        DriverInfo info = drivers.get(type);
        return info != null && info.available();
    }

    private boolean isDriverClassPresent(String className) {
        try {
            Class.forName(className, false, getClass().getClassLoader());
            return true;
        } catch (ClassNotFoundException ex) {
            return false;
        }
    }

    public record DriverInfo(DatabaseType type, String driverClassName, boolean available) {}
}
