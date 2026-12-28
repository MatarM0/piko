package app.morphe.extension.newx.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ProfileLikesTest {
    private final List<Runnable> requests = new ArrayList<>();
    private final List<String> loaded = new ArrayList<>();

    @Test
    public void requestsOnceAndNotifiesTheLatestHeader() {
        ProfileLikes likes = new ProfileLikes((id, name) -> 42, requests::add, Runnable::run);

        assertNull(likes.get(1, "a", () -> loaded.add("first")));
        assertNull(likes.get(1, "a", () -> loaded.add("second")));
        assertEquals(1, requests.size());
        requests.get(0).run();

        assertEquals(List.of("second"), loaded);
        assertEquals(Long.valueOf(42), likes.get(1, "a", () -> loaded.add("third")));
        assertEquals(1, requests.size());
    }

    @Test
    public void readsTheCountOfTheRightAccount() throws IOException {
        String response = "{\"code\":200,\"user\":{\"id\":\"12\",\"likes\":3456}}";
        assertEquals(3456, ProfileLikes.parse(response, 12));
        assertThrows(IOException.class, () -> ProfileLikes.parse(response, 13));
        assertThrows(IOException.class, () -> ProfileLikes.parse("{\"code\":404}", 12));
    }
}
