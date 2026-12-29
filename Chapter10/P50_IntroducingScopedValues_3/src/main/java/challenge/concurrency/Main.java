package challenge.concurrency;

import java.lang.ScopedValue.Carrier;
import java.util.Arrays;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<Integer> SRC_BEGIN = ScopedValue.newInstance();
    private static final ScopedValue<Integer> SRC_END = ScopedValue.newInstance();
    private static final ScopedValue<char[]> DST = ScopedValue.newInstance();
    private static final ScopedValue<Integer> DST_BEGIN = ScopedValue.newInstance();    
    
    public static void printSubchars(String str) {
        
        str.getChars(SRC_BEGIN.orElse(0), SRC_END.orElse(str.length()),
                DST.orElseThrow(IllegalArgumentException::new),
                DST_BEGIN.orElse(0));   
        
        logger.info(Arrays.toString(DST.get()));
    }        

    public static void main(String[] args) {

        logger.info("ScopedValue/Runnable");
        logger.info("--------------------");

        // DON'T DO THIS SINCE IT IS AN ANTI-PATTERN!
        Carrier srcBeginCr = ScopedValue.where(SRC_BEGIN, 0);
        Carrier srcEndCr = ScopedValue.where(SRC_END, 5);
        Carrier dstCr = ScopedValue.where(DST, new char[5]);
        Carrier dstBeginCr = ScopedValue.where(DST_BEGIN, 0);

        "Hello World".getChars(
                srcBeginCr.get(SRC_BEGIN), srcEndCr.get(SRC_END), 
                dstCr.get(DST), dstBeginCr.get(DST_BEGIN));

        logger.info(Arrays.toString(dstCr.get(DST)));

        // TECHNICALLY VALID, BUT STILL A DESIGN ANTI-PATTERN!
        ScopedValue.where(SRC_BEGIN, 0).where(SRC_END, 5)
                .where(DST, new char[5]).where(DST_BEGIN, 0)
                .run(() -> printSubchars("HelloWorld"));                       
    }
}
