package demo.town;

import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

/** The page asks for one picture after the other, and says what the visitor did. */
@Singleton
@WebSocket(path = "/town")
public class TownSocket {

    private static final Logger LOG = Logger.getLogger("Town");

    /** @param doing while it starts */
    public record News(boolean ready, String doing, Show.State state) {
    }

    @Inject
    Show show;
    @Inject
    ObjectMapper json;

    @OnTextMessage
    void asked(String text, WebSocketConnection from) throws Exception {
        if (!show.ready()) {
            send(from, new News(false, show.doing(), null), null);
            return;
        }
        var frame = show.frame(json.readValue(text, Show.Wish.class));
        send(from, new News(true, null, frame.state()), frame.picture());
    }

    private void send(WebSocketConnection to, News news, byte[] picture) {
        try { // one after the other, or two pictures get mixed up on their way
            if (to.isOpen()) {
                to.sendTextAndAwait(json.writeValueAsString(news));
                if (picture != null) {
                    to.sendBinaryAndAwait(Buffer.buffer(picture));
                }
            }
        } catch (RuntimeException e) {
            LOG.debug("Nobody is there", e); // the page left just now
        }
    }
}
