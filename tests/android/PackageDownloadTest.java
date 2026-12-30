// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Host JVM tests for {@link PackageDownload}. */
final class PackageDownloadTest {
    private static String sha256(byte[] data) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        StringBuilder hex = new StringBuilder(64);
        for (byte b : d.digest(data)) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAIL: " + what);
    }

    private static void expectIOError(RunnableIO r, String what) {
        try {
            r.run();
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("FAIL (expected IOException): " + what);
    }

    @FunctionalInterface
    private interface RunnableIO {
        void run() throws IOException;
    }

    public static void main(String[] args) throws Exception {
        byte[] payload = "package-payload".getBytes(StandardCharsets.UTF_8);
        String digest = sha256(payload);
        String validLine = "pkg.deb\t" + payload.length + "\t" + digest + "\thttps://example.com/pkg.deb\n";

        List<PackageDownload.Item> parsed = PackageDownload.parse(validLine);
        check(parsed.size() == 1 && "pkg.deb".equals(parsed.get(0).name), "valid listing parses");
        expectIOError(() -> PackageDownload.parse(validLine + validLine), "duplicate name rejected");
        expectIOError(() -> PackageDownload.parse("a\\b\t1\t" + digest + "\thttps://example.com/a"), "backslash rejected");
        expectIOError(() -> PackageDownload.parse("a\rb\t1\t" + digest + "\thttps://example.com/a"), "CR rejected");
        expectIOError(() -> PackageDownload.parse("a\0b\t1\t" + digest + "\thttps://example.com/a"), "NUL rejected");

        Path tmp = Files.createTempDirectory("package-dl-test-");
        try {
            // 1. Pre-existing symlink at .part must be replaced without modifying its target.
            Path dir = tmp.resolve("dl");
            Files.createDirectories(dir);
            Path sentinel = tmp.resolve("sentinel");
            Files.write(sentinel, "keep".getBytes(StandardCharsets.UTF_8));
            Path partLink = dir.resolve("pkg.deb.part");
            Files.createSymbolicLink(partLink, sentinel);

            PackageDownload.fetch(parsed, dir.toFile(),
                    url -> new ByteArrayInputStream(payload),
                    (done, total) -> { },
                    new AtomicBoolean(false));
            check("keep".equals(new String(Files.readAllBytes(sentinel), StandardCharsets.UTF_8)),
                    "sentinel untouched when .part was a symlink");
            check(PackageDownload.ready(dir.toFile()), "ready marker written");
            check(Arrays.equals(payload, Files.readAllBytes(dir.resolve("pkg.deb"))),
                    "downloaded content matches");

            // 2. Cached symlink matching size and digest must not be reused as a regular file.
            Path dir2 = tmp.resolve("dl2");
            Files.createDirectories(dir2);
            Path realFile = tmp.resolve("real.deb");
            Files.write(realFile, payload);
            Files.createSymbolicLink(dir2.resolve("pkg.deb"), realFile);
            AtomicBoolean fetched = new AtomicBoolean(false);
            PackageDownload.fetch(parsed, dir2.toFile(),
                    url -> {
                        fetched.set(true);
                        return new ByteArrayInputStream(payload);
                    },
                    (done, total) -> { },
                    new AtomicBoolean(false));
            check(fetched.get(), "symlinked cached file is re-fetched");
            check(Files.isRegularFile(dir2.resolve("pkg.deb"), LinkOption.NOFOLLOW_LINKS),
                    "symlinked cached file replaced by regular file");

            // 3. Overflowing total download size must fail cleanly before fetching.
            List<PackageDownload.Item> overflow = Arrays.asList(
                    new PackageDownload.Item("a.deb", Long.MAX_VALUE, digest, "https://example.com/a"),
                    new PackageDownload.Item("b.deb", 1, digest, "https://example.com/b"));
            AtomicBoolean overflowFetched = new AtomicBoolean(false);
            try {
                PackageDownload.fetch(overflow, tmp.resolve("dl3").toFile(),
                        url -> {
                            overflowFetched.set(true);
                            return new ByteArrayInputStream(payload);
                        },
                        (done, total) -> { },
                        new AtomicBoolean(false));
                throw new AssertionError("FAIL (expected IOException): total size overflow rejected");
            } catch (IOException expected) {
                check(expected.getMessage() != null && expected.getMessage().contains("overflow"),
                        "total size overflow error message");
            }
            check(!overflowFetched.get(), "overflow rejected before calling fetcher");

            // 4. items() must reject non-zero fwprep exit status even after valid output lines.
            File fakeFwprep = tmp.resolve("fake-fwprep.sh").toFile();
            Files.write(fakeFwprep.toPath(), ("#!/bin/sh\nprintf '" + validLine.replace("\n", "\\n") + "'\nexit 2\n")
                    .getBytes(StandardCharsets.UTF_8));
            check(fakeFwprep.setExecutable(true), "chmod fake-fwprep.sh");
            expectIOError(() -> PackageDownload.items(fakeFwprep), "non-zero fwprep bootstrap list exit rejected");

            // 5. archive().close() must reap child process and report non-zero exit.
            File fakeTar = tmp.resolve("fake-tar.sh").toFile();
            Files.write(fakeTar.toPath(), "#!/bin/sh\necho hi\nexit 3\n".getBytes(StandardCharsets.UTF_8));
            check(fakeTar.setExecutable(true), "chmod fake-tar.sh");
            PackageBootstrap.Archive archive = PackageDownload.archive(fakeTar, dir.toFile());
            check(archive != null, "archive created");
            expectIOError(() -> {
                try (InputStream in = archive.open()) {
                    byte[] b = new byte[16];
                    while (in.read(b) != -1) { }
                }
            }, "non-zero fwprep bootstrap tar exit reported");

            // 6. stagedIrisinItem must take the one pinned package for a layout,
            //    and reject a listing that names none or more than one.
            File fakeStaged = tmp.resolve("fake-staged.sh").toFile();
            String stagedLine = "wiki.qaq.irisin_5.2.2_iphoneos-arm64e.deb\t5048612\t" + digest
                    + "\thttps://example.com/irisin.deb\n";
            Files.write(fakeStaged.toPath(), ("#!/bin/sh\nif [ \"$2\" = staged ] && [ \"$3\" = roothide ]; then printf '"
                    + stagedLine.replace("\n", "\\n") + "'; elif [ \"$2\" = staged ] && [ \"$3\" = twice ]; then printf '"
                    + stagedLine.replace("\n", "\\n") + "'; printf '" + stagedLine.replace("\n", "\\n")
                    + "'; else exit 2; fi\n").getBytes(StandardCharsets.UTF_8));
            check(fakeStaged.setExecutable(true), "chmod fake-staged.sh");
            PackageDownload.Item staged = PackageDownload.stagedIrisinItem(fakeStaged, "roothide");
            check("wiki.qaq.irisin_5.2.2_iphoneos-arm64e.deb".equals(staged.name) && staged.size == 5048612L,
                    "staged Irisin item for roothide");
            expectIOError(() -> PackageDownload.stagedIrisinItem(fakeStaged, "rootless"),
                    "staged Irisin item for another layout rejected");
            expectIOError(() -> PackageDownload.stagedIrisinItem(fakeStaged, "twice"),
                    "staged Irisin listing with two packages rejected");
        } finally {
            Files.walk(tmp).sorted((a, b) -> b.compareTo(a)).forEach(p -> p.toFile().delete());
        }
        System.out.println("PackageDownloadTest: PASS");
    }
}
