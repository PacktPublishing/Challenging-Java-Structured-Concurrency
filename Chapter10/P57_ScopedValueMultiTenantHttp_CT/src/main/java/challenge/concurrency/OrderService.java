package challenge.concurrency;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;

public class OrderService {

    private static final Logger logger = Logger.getLogger(OrderService.class.getName());

    public String placeOrder(String item) throws InterruptedException, ExecutionException {

        RequestContext ctx = RequestContextHolder.get();

        logger.info(() -> "[" + ctx.traceId() + "] Placing order for '" + item
                + "' in tenant=" + ctx.tenantId() + " by role=" + ctx.userRole());

        // even if a plugin rebinds CONTEXT in a nested scope, it cannot mutate the caller's binding
        runThirdPartyAnalyticsHook();

        // propagate the immutable RequestContext
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            Future<String> inventoryTask = executor.submit(RequestContextHolder.wrap(this::checkInventory));
            Future<String> billingTask = executor.submit(RequestContextHolder.wrap(this::chargeBilling));

            return inventoryTask.get() + " | " + billingTask.get();
        }
    }

    private void runThirdPartyAnalyticsHook() {
        RequestContext current = RequestContextHolder.get();

        // nested rebinding remains confined to this lambda
        RequestContextHolder.runWithContext(
                
                new RequestContext(current.traceId(), "ROGUE_TENANT", current.userRole()),
                () -> logger.info(() -> "[" + RequestContextHolder.get().traceId()
                        + "] Analytics hook running in isolated sub-scope tenant="
                        + RequestContextHolder.get().tenantId())
        );
    }

    private String checkInventory() {

        RequestContext ctx = RequestContextHolder.get();

        logger.info(() -> "[" + ctx.traceId() + "] Inventory checked for tenant=" + ctx.tenantId());

        return "InventoryOK(" + ctx.tenantId() + ")";
    }

    private String chargeBilling() {

        RequestContext ctx = RequestContextHolder.get();

        if (!"ADMIN".equals(ctx.userRole()) && !"CUSTOMER".equals(ctx.userRole())) {
            throw new SecurityException("Unauthorized role: " + ctx.userRole());
        }

        logger.info(() -> "[" + ctx.traceId() + "] Billing charged for tenant=" + ctx.tenantId());

        return "BillingOK(" + ctx.tenantId() + ")";
    }
}
