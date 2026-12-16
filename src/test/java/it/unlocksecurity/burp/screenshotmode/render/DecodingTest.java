package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.DecodeStep;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class DecodingTest {

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64url(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void peelsUrlThenBase64() {
        String cookie = java.net.URLEncoder.encode(
            b64("{\"user\":\"alice\",\"role\":\"admin\"}"),
            StandardCharsets.UTF_8
        );
        assertTrue(cookie.contains("%3D"), "padding URL-encoded: " + cookie);
        Decoding.Result result = Decoding.auto(cookie).orElseThrow();
        assertEquals(List.of(DecodeStep.URL, DecodeStep.BASE64), result.steps());
        assertEquals("{\"user\":\"alice\",\"role\":\"admin\"}", result.text());
        assertFalse(result.binary());
    }

    @Test
    void readsAJwtsHeaderAndPayloadAndStops() {
        String jwt = b64url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}") + "." + b64url("{\"sub\":\"42\"}") + ".c2lnbmF0dXJl";
        Decoding.Result result = Decoding.auto(jwt).orElseThrow();
        assertEquals(List.of(DecodeStep.JWT), result.steps());
        assertEquals("{\"alg\":\"HS256\",\"typ\":\"JWT\"}\n{\"sub\":\"42\"}", result.text());
    }

    @Test
    void decodesHtmlHexAndBase64Url() {
        assertEquals(
            "<script>alert('x')</script>",
            Decoding.auto("&lt;script&gt;alert(&#39;x&#x27;)&lt;/script&gt;").orElseThrow().text()
        );
        assertEquals(List.of(DecodeStep.HEX), Decoding.auto("68656c6c6f20776f726c64").orElseThrow().steps());
        Decoding.Result url = Decoding.auto(b64url("??>>user~data??")).orElseThrow();
        assertEquals(List.of(DecodeStep.BASE64_URL), url.steps());
        assertEquals("??>>user~data??", url.text());
    }

    @Test
    void inflatesGzipFoundInBase64() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write("compressed secret".getBytes(StandardCharsets.UTF_8));
        }
        String encoded = Base64.getEncoder().encodeToString(bytes.toByteArray());
        Decoding.Result result = Decoding.auto(encoded).orElseThrow();
        assertEquals(List.of(DecodeStep.BASE64, DecodeStep.GZIP), result.steps());
        assertEquals("compressed secret", result.text());
    }

    @Test
    void leavesTextThatOnlyLooksEncodedAlone() {
        for (String plain : List.of(
            "admin123",
            "username",
            "deadbeefcafebabe",
            "550e8400-e29b-41d4-a716-446655440000",
            "Tom & Jerry;",
            "50% off",
            "hello"
        )) {
            assertTrue(Decoding.auto(plain).isEmpty(), plain + " is not encoded");
        }
    }

    @Test
    void appliesTheStepsAskedAndSaysWhichOneFailed() {
        // Nothing to URL-decode: the step passes the text through, as in Burp's Decoder.
        Decoding.Result result = Decoding.steps(
            java.net.URLEncoder.encode(b64("a+b"), StandardCharsets.UTF_8),
            List.of(DecodeStep.URL, DecodeStep.BASE64)
        );
        assertEquals("a+b", result.text());
        assertNull(result.problem());

        Decoding.Result failed = Decoding.steps("not base64!", List.of(DecodeStep.BASE64, DecodeStep.URL));
        assertEquals(List.of(), failed.steps());
        assertEquals("not valid Base64", failed.problem());
        assertEquals("not base64!", failed.text(), "what it could decode");
    }

    @Test
    void showsBytesThatAreNotTextAsDots() {
        Decoding.Result result = Decoding.steps(
            Base64.getEncoder().encodeToString(new byte[] { 'A', 0, (byte) 0xff, 'B' }),
            List.of(DecodeStep.BASE64)
        );
        assertTrue(result.binary());
        assertEquals("A..B", result.text());
    }

    @Test
    void capsWhatItShows() {
        String encoded = b64("x".repeat(Decoding.MAX_SHOWN + 10));
        Decoding.Result result = Decoding.auto(encoded).orElseThrow();
        assertTrue(
            result.text().endsWith("[… 10 more characters]"),
            result.text().substring(result.text().length() - 40)
        );
    }
}
