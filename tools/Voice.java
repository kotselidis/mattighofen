///usr/bin/env jbang "$0" "$@" ; exit $?
//JAVA 25
//DEPS com.qxotic:jinfer-kokoro:0.4.1
//DEPS com.qxotic:jam-native:0.4.1
//DEPS com.fasterxml.jackson.core:jackson-databind:2.20.0
//RUNTIME_OPTIONS --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.qxotic.jinfer.models.kokoro.Kokoro;
import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;

/** Makes the narrator's lines from tools/speech.txt: Kokoro, a speech network, in jinfer. Needs ffmpeg. The first run downloads the network, 164 MB. */
class Voice {

    static final String FROM = "https://huggingface.co/simonfxr/kokoro.cpp-GGUF/resolve/c64650d0950e0b718b6eeb2f18620e25daf5c90b/";
    static final double SPEED = 0.9; // calm

    public static void main(String[] args) throws Exception {
        var model = get("kokoro-82m-f16.gguf", "597926de84f5550e1526ce0abde4e496209d464afc9274d8603d14f3c04d1f67");
        var heart = get("voices/kokoro-voice-af_heart.gguf", "c2f44076dfb8f9c098a85d634f6d6b46b038f80e3afdf695ff3b90f6d9ef473f");
        var speech = Kokoro.load(model, heart, Arena.ofAuto());
        var state = speech.newState();
        int rate = speech.configuration().sampleRate();
        var tokens = new HashMap<Integer, Integer>();
        String[] all = speech.configuration().tokens();
        for (int i = 0; i < all.length; i++) {
            if (all[i] != null && !all[i].isEmpty()) {
                tokens.put(all[i].codePointAt(0), i);
            }
        }
        var folder = Path.of("src/main/resources/META-INF/resources/voice");
        var json = new ObjectMapper();
        var lines = json.readTree(folder.resolve("lines.json").toFile());
        for (String line : Files.readAllLines(Path.of("tools/speech.txt"))) {
            String[] w = line.split("\\|");
            var sound = new ByteArrayOutputStream();
            for (String breath : w[1].split("¦")) {
                breath.codePoints().filter(c -> !tokens.containsKey(c)).forEach(c -> System.out.println(w[0] + ": she cannot say " + Character.toString(c)));
                float[] part = speech.synthesize(state, breath.codePoints().filter(tokens::containsKey).map(tokens::get).toArray(), SPEED, 0);
                var bytes = ByteBuffer.allocate(4 * part.length).order(ByteOrder.LITTLE_ENDIAN);
                bytes.asFloatBuffer().put(part);
                sound.write(bytes.array());
            }
            var ffmpeg = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", "" + rate, "-ac", "1", "-i", "-", "-map_metadata", "-1", "-c:a", "libmp3lame", "-b:a", "48k", folder.resolve(w[0] + ".mp3").toString())
                    .redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (var in = ffmpeg.getOutputStream()) {
                sound.writeTo(in);
            }
            if (ffmpeg.waitFor() != 0) {
                throw new IllegalStateException("ffmpeg failed");
            }
            double seconds = Math.round(sound.size() / 4.0 / rate * 10) / 10.0;
            for (var l : lines) {
                if (l.get("id").asText().equals(w[0])) {
                    ((ObjectNode) l).put("seconds", seconds);
                }
            }
            System.out.println(w[0] + " " + seconds + " s");
        }
        Files.writeString(folder.resolve("lines.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(lines) + "\n");
    }

    static Path get(String name, String sha256) throws Exception {
        var to = Path.of(System.getProperty("user.home"), ".cache", "big-jar-bang", "voice", Path.of(name).getFileName().toString());
        if (!Files.exists(to)) {
            Files.createDirectories(to.getParent());
            try (var in = URI.create(FROM + name).toURL().openStream()) {
                Files.copy(in, to);
            }
        }
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(to))).equals(sha256)) {
            throw new IllegalStateException("The download is damaged: " + to);
        }
        return to;
    }
}
