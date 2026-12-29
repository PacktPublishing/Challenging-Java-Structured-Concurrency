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

        // #1: Any downstream method/plugin can mutate the context
        runThirdPartyAnalyticsHook();

        // #2: Copy InheritableThreadLocal maps for the spawned childs
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            
            Future<String> inventoryTask = executor.submit(this::checkInventory);
            Future<String> billingTask = executor.submit(this::chargeBilling);

            return inventoryTask.get() + " | " + billingTask.get();
        }
    }

    private void runThirdPartyAnalyticsHook() {
        
        RequestContext current = RequestContextHolder.get();
        
        // Bug: code overwrites tenantId for the rest of the request
        RequestContextHolder.set(new RequestContext(current.traceId(), "ROGUE_TENANT", current.userRole()));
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
