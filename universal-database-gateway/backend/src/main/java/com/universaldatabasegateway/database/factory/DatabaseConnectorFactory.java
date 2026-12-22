package com.universaldatabasegateway.database.factory;

import com.universaldatabasegateway.database.connector.DatabaseConnector;
import com.universaldatabasegateway.exception.GatewayException;
import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class DatabaseConnectorFactory {

    private final Map<DatabaseType, DatabaseConnector> connectors = new EnumMap<>(DatabaseType.class);

    public DatabaseConnectorFactory(List<DatabaseConnector> connectorList) {
        for (DatabaseConnector connector : connectorList) {
            DatabaseType type = connector.getDatabaseType();
            if (connectors.containsKey(type)) {
                throw new IllegalStateException("Duplicate DatabaseConnector registered for " + type);
            }
            connectors.put(type, connector);
        }
    }

    public DatabaseConnector getConnector(DatabaseType type) {
        if (type == null) {
            throw new GatewayException("UNSUPPORTED_DATABASE_TYPE",
                    "Database type is required.", HttpStatus.BAD_REQUEST);
        }
        DatabaseConnector connector = connectors.get(type);
        if (connector == null) {
            throw new GatewayException("UNSUPPORTED_DATABASE_TYPE",
                    "Unsupported database type: " + type, HttpStatus.BAD_REQUEST);
        }
        return connector;
    }

    public Collection<DatabaseType> getSupportedTypes() {
        return connectors.keySet();
    }
}
