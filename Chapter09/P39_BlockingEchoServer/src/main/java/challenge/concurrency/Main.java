package challenge.concurrency;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final String SERVER_IP = "127.0.0.1";
    private static final int SERVER_PORT = 4444;

    public static void main(String[] args) {
        
        try (ServerSocketChannel serverSC = ServerSocketChannel.open();
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            serverSC.setOption(StandardSocketOptions.SO_RCVBUF, 4 * 1024);
            serverSC.setOption(StandardSocketOptions.SO_REUSEADDR, true);
            serverSC.bind(new InetSocketAddress(SERVER_IP, SERVER_PORT));

            logger.info(() -> "Waiting for clients on " + SERVER_IP + ":" + SERVER_PORT + " ...");

            while (!Thread.currentThread().isInterrupted()) {
                SocketChannel acceptSC = serverSC.accept();

                executor.submit(() -> {
                    try (acceptSC) {
                        messageEcho(acceptSC, ByteBuffer.allocate(1024));
                    } catch (IOException ex) {
                        logger.severe(() -> "Client error: " + ex);
                    }
                });
            }
        } catch (IOException ex) {
            logger.severe(() -> "Server error: " + ex);
        }
    }

    public static void messageEcho(SocketChannel acceptSC, ByteBuffer buffer) throws IOException {
        logger.log(Level.INFO, "Connected to client: {0}", acceptSC.getRemoteAddress());

        while (acceptSC.read(buffer) != -1) {
            buffer.flip();

            while (buffer.hasRemaining()) {
                acceptSC.write(buffer);
            }

            if (buffer.limit() >= Integer.BYTES && buffer.getInt(0) == 50) {
                logger.log(Level.INFO, "Received 50. Closing connection with: {0}", 
                        acceptSC.getRemoteAddress());
                break;
            }

            buffer.clear();
        }
    }
}
