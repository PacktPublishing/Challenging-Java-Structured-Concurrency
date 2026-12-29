package challenge.concurrency;

import java.util.UUID;

public final class IdGenerator {   
    
    private IdGenerator() {
        throw new AssertionError("Cannot be instantiated");
    }
    
    public static String fetchStringId() {
        return UUID.randomUUID().toString();
    }    
}