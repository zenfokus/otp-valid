package com.beemdevelopment.aegis.vault.sync;
import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.MasterKey;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.nio.file.Files;
import java.io.File;
import java.util.Arrays;
@RunWith(RobolectricTestRunner.class)
public class WebDavCredentialStoreTest {
    private Preferences prefs;
    private Context context;
    private WebDavCredentialStore store;
    private MasterKey key;
    private final Uri uri = Uri.parse("https://example.org/vault");
    @Before public void setup() {
        context = ApplicationProvider.getApplicationContext();
        prefs = new Preferences(context); prefs.clearSyncState(true);
        prefs.setSyncUri(uri); store = new WebDavCredentialStore(prefs); key = MasterKey.generate();
    }
    private void save() throws Exception { store.save(uri, key, "alice", "unique-secret-123".toCharArray()); }
    @Test public void roundtripAndWipe() throws Exception {
        char[] password = "päss\"\\\n秘密".toCharArray(); char[] expected = password.clone();
        store.save(uri, key, "alice", password);
        assertArrayEquals(new char[password.length], password);
        WebDavCredentialStore.Credentials loaded = store.load(uri, key);
        assertEquals("alice", loaded.user); assertArrayEquals(expected, loaded.password);
        loaded.close(); assertArrayEquals(new char[expected.length], loaded.password);
    }
    @Test public void rejectedTargetStillWipesPassword() {
        char[] password = "secret".toCharArray();
        assertThrows(Exception.class, () -> store.save(Uri.parse("http://example.org/vault"), key, "alice", password));
        assertArrayEquals(new char[password.length], password);
        assertFalse(store.exists());
    }
    @Test public void wrongKey() throws Exception { save(); assertThrows(Exception.class, () -> store.load(uri, MasterKey.generate())); }
    @Test public void otherTarget() throws Exception { save(); assertThrows(Exception.class, () -> store.load(Uri.parse("https://example.org/other"), key)); }
    @Test public void canonicalTarget() throws Exception {
        save(); try (WebDavCredentialStore.Credentials c = store.load(Uri.parse("https://EXAMPLE.org:443/vault"), key)) { assertEquals("alice", c.user); }
    }
    @Test public void clearDeletes() throws Exception { save(); prefs.clearSyncState(); assertFalse(store.exists()); }
    @Test public void targetChangeDeletes() throws Exception { save(); prefs.setSyncUri(Uri.parse("https://example.org/other")); assertFalse(store.exists()); }
    @Test public void noPlaintextOnDiskOrPreferences() throws Exception {
        save();
        String encoded = new String(Files.readAllBytes(new File(prefs.getSyncDirectory(),
                "webdav-credentials.json").toPath()), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(new org.json.JSONObject(encoded).has("user_hash"));
        for (File root : new File[]{context.getFilesDir(), new File(context.getApplicationInfo().dataDir, "shared_prefs")}) {
            if (!root.exists()) { continue; }
            try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(root.toPath())) {
                for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths.filter(Files::isRegularFile)::iterator) {
                    assertFalse(path.toString(), new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.ISO_8859_1).contains("unique-secret-123"));
                }
            }
        }
        assertFalse(android.preference.PreferenceManager.getDefaultSharedPreferences(context).getAll().toString().contains("unique-secret-123"));
    }
}
