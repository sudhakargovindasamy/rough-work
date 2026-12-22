package com.universaldatabasegateway.security;

import com.universaldatabasegateway.config.GatewaySecurityProperties;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Prevents SSRF and unauthorized network scanning by validating destination hosts,
 * resolved IP addresses, and ports before establishing any JDBC connection.
 */
@Component
public class NetworkPolicyValidator {

    private final GatewaySecurityProperties.NetworkPolicy policy;
    private final Set<String> allowedHosts;
    private final Set<String> deniedHosts;
    private final Set<Integer> allowedPorts;

    public NetworkPolicyValidator(GatewaySecurityProperties properties) {
        this.policy = properties.networkPolicy();
        this.allowedHosts = parseStringSet(policy.allowedHosts());
        this.deniedHosts = parseStringSet(policy.deniedHosts());
        this.allowedPorts = parsePortSet(policy.allowedPorts());
    }

    public void validateTarget(String host, int port) {
        if (host == null || host.isBlank()) {
            throw new SecurityPolicyException("INVALID_HOST", "Hostname or IP address is required.");
        }
        String normalizedHost = host.trim().toLowerCase();

        // Block control chars, whitespace, URL syntax injection characters
        if (normalizedHost.matches(".*[\\s/@?#:].*") && !isValidBracketedIpv6(normalizedHost) && !normalizedHost.contains(":")) {
            throw new SecurityPolicyException("INVALID_HOST", "Hostname contains disallowed characters.");
        }

        if (port < 1 || port > 65535) {
            throw new SecurityPolicyException("INVALID_PORT", "Port must be between 1 and 65535.");
        }
        if (!allowedPorts.isEmpty() && !allowedPorts.contains(port)) {
            throw new SecurityPolicyException("PORT_NOT_ALLOWED",
                    "Port " + port + " is blocked by the gateway network policy.");
        }
        if (deniedHosts.contains(normalizedHost)) {
            throw new SecurityPolicyException("HOST_DENIED",
                    "Connection to the specified host is denied by gateway network policy.");
        }
        if (!allowedHosts.isEmpty() && !matchesAllowlist(normalizedHost)) {
            throw new SecurityPolicyException("HOST_NOT_ALLOWED",
                    "Host is not in the gateway allowed-hosts policy.");
        }

        // Resolve DNS and inspect actual destination IPs to prevent DNS rebinding / metadata SSRF
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(normalizedHost);
        } catch (UnknownHostException ex) {
            throw new SecurityPolicyException("INVALID_HOST",
                    "Hostname could not be resolved.");
        }

        for (InetAddress address : addresses) {
            validateResolvedAddress(address);
        }
    }

    void validateResolvedAddress(InetAddress address) {
        if (policy.blockCloudMetadata() && isCloudMetadataAddress(address)) {
            throw new SecurityPolicyException("SSRF_BLOCKED",
                    "Connections to cloud metadata endpoints are strictly forbidden.");
        }
        if (address.isAnyLocalAddress() || address.isMulticastAddress()) {
            throw new SecurityPolicyException("SSRF_BLOCKED",
                    "Connections to wildcard or multicast addresses are not permitted.");
        }
        if (!policy.allowLoopback() && address.isLoopbackAddress()) {
            throw new SecurityPolicyException("LOOPBACK_BLOCKED",
                    "Loopback database connections are disabled by network policy.");
        }
        if (!policy.allowPrivateRanges() && (address.isSiteLocalAddress() || address.isLinkLocalAddress() || isUniqueLocalIpv6(address))) {
            throw new SecurityPolicyException("PRIVATE_NETWORK_BLOCKED",
                    "Connections to private or link-local IP ranges are disabled by network policy.");
        }
    }

    private boolean isCloudMetadataAddress(InetAddress address) {
        String ip = address.getHostAddress();
        if ("169.254.169.254".equals(ip) || "169.254.170.2".equals(ip) || "100.100.100.200".equals(ip)) {
            return true;
        }
        if (address instanceof Inet4Address) {
            byte[] b = address.getAddress();
            // AWS/GCP/Azure link-local metadata subnet 169.254.0.0/16
            return (b[0] & 0xFF) == 169 && (b[1] & 0xFF) == 254;
        }
        if (address instanceof Inet6Address) {
            return ip.toLowerCase().startsWith("fd00:ec2::254");
        }
        return false;
    }

    private boolean isUniqueLocalIpv6(InetAddress address) {
        if (address instanceof Inet6Address) {
            byte[] b = address.getAddress();
            return (b[0] & 0xFE) == 0xFC; // fc00::/7
        }
        return false;
    }

    private boolean matchesAllowlist(String host) {
        for (String pattern : allowedHosts) {
            if (pattern.equals(host)) {
                return true;
            }
            if (pattern.startsWith("*.") && host.endsWith(pattern.substring(1))) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidBracketedIpv6(String host) {
        return host.startsWith("[") && host.endsWith("]");
    }

    private Set<String> parseStringSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
    }

    private Set<Integer> parsePortSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Integer::parseInt)
                .collect(Collectors.toSet());
    }
}
