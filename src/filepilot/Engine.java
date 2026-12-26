package filepilot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

final class Engine {
    private static final String EXE = Path.of(System.getProperty("filepilot.dir", "."), "filepilot-engine.exe").toString();

    private static void run(List<String> input, Consumer<String[]> out, String... args) throws Exception {
        var cmd = new ArrayList<>(List.of(EXE));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Thread writer = Thread.ofVirtual().start(() -> {
            try (var w = new PrintWriter(p.getOutputStream(), false, StandardCharsets.UTF_8)) {
                input.forEach(w::println);
            }
        });
        try (var r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) out.accept(line.split("\t", 3));
        }
        writer.join();
        if (p.waitFor() != 0) throw new IOException("Engine failed");
    }

    static void scan(String root, Consumer<String[]> out) throws Exception {
        run(List.of(), out, "scan", root);
    }

    static int delete(List<String> paths) throws Exception {
        int[] failed = {0};
        run(paths, a -> { if (a[0].equals("FAIL")) failed[0]++; }, "delete");
        return failed[0];
    }

    static boolean isProtected(File f) {
        try {
            return new ProcessBuilder(EXE, "check", f.getAbsolutePath()).start().waitFor() != 0;
        } catch (Exception e) {
            return true;
        }
    }
}
