package challenge.concurrency;

public record RequestContext(String traceId, String tenantId, String userRole) {}
