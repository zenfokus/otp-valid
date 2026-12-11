package com.beemdevelopment.aegis.icons;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class IconPackDownloaderTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void allowsOnlyHttpsToGitHub() {
        assertTrue(IconPackDownloader.isAllowed(IconPackDownloader.DOWNLOAD_URL));
        assertTrue(IconPackDownloader.isAllowed("https://objects.githubusercontent.com/github-production-release-asset/x"));
        assertTrue(IconPackDownloader.isAllowed("https://release-assets.githubusercontent.com/x?sig=1"));

        assertFalse(IconPackDownloader.isAllowed("http://github.com/aegis-icons/aegis-icons"));
        assertFalse(IconPackDownloader.isAllowed("https://example.com/aegis-icons.zip"));
        assertFalse(IconPackDownloader.isAllowed("https://github.com.example.com/x"));
        assertFalse(IconPackDownloader.isAllowed("https://evilgithub.com/x"));
        assertFalse(IconPackDownloader.isAllowed("https://user@github.com/x"));
        assertFalse(IconPackDownloader.isAllowed("https://github.com:8443/x"));
        assertFalse(IconPackDownloader.isAllowed("https://api.github.com/repos/x"));
        assertFalse(IconPackDownloader.isAllowed("ftp://github.com/x"));
        assertFalse(IconPackDownloader.isAllowed("not a url"));
    }

    @Test
    public void rejectsUnsafeEntryNames() {
        assertTrue(IconPackDownloader.isSafeEntryName("pack.json"));
        assertTrue(IconPackDownloader.isSafeEntryName("icons/1_Primary/Example.svg"));
        assertTrue(IconPackDownloader.isSafeEntryName("icons/a..b.svg"));

        assertFalse(IconPackDownloader.isSafeEntryName("../pack.json"));
        assertFalse(IconPackDownloader.isSafeEntryName("icons/../../x.svg"));
        assertFalse(IconPackDownloader.isSafeEntryName("/etc/x"));
        assertFalse(IconPackDownloader.isSafeEntryName("icons\\x.svg"));
        assertFalse(IconPackDownloader.isSafeEntryName("C:/x.svg"));
        assertFalse(IconPackDownloader.isSafeEntryName(""));
    }

    @Test
    public void acceptsPackWithDefinition() throws IOException {
        File zip = writeZip("pack.json", "icons/a.svg");
        IconPackDownloader.validatePack(zip);
    }

    @Test
    public void rejectsPackWithoutDefinition() throws IOException {
        File zip = writeZip("icons/a.svg");
        assertThrows(zip);
    }

    @Test
    public void rejectsPackWithTraversal() throws IOException {
        File zip = writeZip("pack.json", "../outside.svg");
        assertThrows(zip);
    }

    @Test
    public void rejectsFileThatIsNoZip() throws IOException {
        File file = folder.newFile("plain.zip");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write("not a zip".getBytes(StandardCharsets.UTF_8));
        }
        assertThrows(file);
    }

    private static void assertThrows(File zip) {
        try {
            IconPackDownloader.validatePack(zip);
            fail("Expected the pack to be rejected");
        } catch (IOException ignored) {
        }
    }

    private File writeZip(String... names) throws IOException {
        File file = folder.newFile();
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(file))) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name));
                out.write("{}".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }
}
