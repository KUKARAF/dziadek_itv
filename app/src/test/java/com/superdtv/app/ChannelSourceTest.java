package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ChannelSourceTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final ChannelSource.Opener BUILT_IN = text(
            "{\"channels\":[{\"number\":1,\"name\":\"asset\",\"type\":\"dvb\",\"match\":\"a\"}]}");

    private static ChannelSource.Opener text(String text) {
        return () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private File device(String text) throws IOException {
        File file = folder.newFile();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test
    public void deviceFileWins() throws IOException {
        File file = device("{\"channels\":[{\"number\":2,\"name\":\"device\",\"type\":\"dvb\",\"match\":\"d\"}]}");
        ChannelList list = ChannelSource.load(file, BUILT_IN, null);
        assertEquals(1, list.size());
        assertEquals("device", list.first().name);
    }

    @Test
    public void missingDeviceFileUsesBuiltInQuietly() {
        ChannelList list = ChannelSource.load(new File(folder.getRoot(), "none"), BUILT_IN, null);
        assertEquals("asset", list.first().name);
        assertTrue(list.problems.isEmpty());
    }

    @Test
    public void badDeviceFileFallsBackWithoutQuotingIt() throws IOException {
        StringBuilder deep = new StringBuilder("{\"channels\":");
        for (int i = 0; i < 100000; i++) deep.append('[');
        String[] bad = {"", "not json secret", "{\"channels\":5}", "{\"channels\":[]}",
                "{\"channels\":[{\"number\":0}]}", deep.toString(),
                new String(new char[2 << 20]).replace('\0', ' ')};
        for (String text : bad) {
            ChannelList list = ChannelSource.load(device(text), BUILT_IN, null);
            assertEquals("asset", list.first().name);
            assertFalse(list.problems.toString().contains("secret"));
            assertEquals(1, list.problems.size());
        }
        // Not a file at all.
        assertEquals("asset", ChannelSource.load(folder.newFolder(), BUILT_IN, null).first().name);
    }

    @Test
    public void deviceFileWithoutTheWantedTypeFallsBack() throws IOException {
        File file = device("{\"channels\":[{\"number\":2,\"type\":\"dvb\",\"match\":\"d\"}]}");
        ChannelSource.Opener iptv = text(
                "{\"channels\":[{\"number\":5,\"type\":\"iptv\",\"url\":\"u\"}]}");
        assertEquals(5, ChannelSource.load(file, iptv, Channel.Type.IPTV).first().number);
    }

    @Test
    public void nothingUsableGivesEmptyList() throws IOException {
        ChannelList list = ChannelSource.load(device("x"), () -> {
            throw new IOException("gone");
        }, null);
        assertTrue(list.isEmpty());
        assertEquals(2, list.problems.size());
    }
}
