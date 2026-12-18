package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.DecodeMode;
import it.unlocksecurity.burp.screenshotmode.model.DecodeStep;
import it.unlocksecurity.burp.screenshotmode.model.DecodedLayout;
import it.unlocksecurity.burp.screenshotmode.model.Disposition;
import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HeightMode;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.MessageMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.model.UrlMode;
import it.unlocksecurity.burp.screenshotmode.model.ViewMode;
import it.unlocksecurity.burp.screenshotmode.model.WidthMode;
import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.MessageData;
import it.unlocksecurity.burp.screenshotmode.render.MessageText;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleStatus;
import it.unlocksecurity.burp.screenshotmode.storage.BuiltInTemplates;
import java.awt.Color;
import java.awt.Font;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class ContentPanelTest {

    private static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    private static ContentPanel rendered(String url, Settings settings) throws Throwable {
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            MessageData data = new MessageData("key", url, "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 0, null, null);
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        return content[0];
    }

    @Test
    void keepsTheSplitRatioWhenResized() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.disposition = it.unlocksecurity.burp.screenshotmode.model.Disposition.VERTICAL;
        ContentPanel content = rendered("https://x/", settings);
        List<Double> saved = new java.util.ArrayList<>();
        onEdt(() -> {
            content.setSize(600, 800);
            RenderPreviewTest.layoutTree(content);
            content.setSplitRatioListener(saved::add);
            content.setSplitRatio(0.4137);
            RenderPreviewTest.layoutTree(content);
            // Until painted, a split pane gives each side its preferred size instead of sharing out a resize.
            content.paint(
                new java.awt.image.BufferedImage(600, 800, java.awt.image.BufferedImage.TYPE_INT_RGB).getGraphics()
            );
            // What "Fit to content" does: the split pane rounds while sharing out the lost height.
            content.setSize(600, 500);
            RenderPreviewTest.layoutTree(content);
        });
        assertEquals(List.of(), saved, "a resize is not a move by the user");

        onEdt(() -> {
            javax.swing.JSplitPane split = (javax.swing.JSplitPane) content.requestPane().getParent();
            split.setDividerLocation(200);
        });
        assertEquals(1, saved.size(), "a move by the user is");
    }

    @Test
    void splitsEvenlyOnlyASplitTheUserSets() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.disposition = Disposition.VERTICAL;
        settings.widthMode = WidthMode.CONTENT;
        settings.heightMode = HeightMode.PIXEL;
        ContentPanel content = rendered("https://x/", settings);
        List<Double> saved = new java.util.ArrayList<>();
        onEdt(() -> {
            content.setSize(600, 800);
            RenderPreviewTest.layoutTree(content);
            content.setSplitRatioListener(saved::add);
            content.setSplitRatio(0.3);
        });
        assertTrue(content.canSplitEvenly(), "stacked: the width fitting the content doesn't set the split");
        assertFalse(content.isSplitEven());
        onEdt(content::splitEvenly);
        assertTrue(content.isSplitEven());
        assertEquals(List.of(0.5), saved, "like a move by the user");

        settings.heightMode = HeightMode.CONTENT;
        onEdt(() -> content.render(sample(), settings, Palette.LIGHT, FONT, FONT, null, null));
        assertFalse(content.canSplitEvenly(), "stacked, fitting the height sets the split");

        settings.disposition = Disposition.HORIZONTAL;
        onEdt(() -> content.render(sample(), settings, Palette.LIGHT, FONT, FONT, null, null));
        assertFalse(content.canSplitEvenly(), "side by side, fitting the width sets the split");

        settings.widthMode = WidthMode.A4;
        onEdt(() -> content.render(sample(), settings, Palette.LIGHT, FONT, FONT, null, null));
        assertTrue(content.canSplitEvenly());

        settings.messages = MessageMode.REQUEST;
        onEdt(() -> content.render(sample(), settings, Palette.LIGHT, FONT, FONT, null, null));
        assertFalse(content.canSplitEvenly(), "one message has no split");
    }

    private static MessageData sample() {
        return new MessageData("key", "https://x/", "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 0, null, null);
    }

    @Test
    void recordsTheRulesThatChangedEachHeaderLine() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.headers.set(
            "Accept",
            it.unlocksecurity.burp.screenshotmode.model.Visibility.HIDE,
            it.unlocksecurity.burp.screenshotmode.storage.HeaderCatalogFile.bundled()
        );
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            String request =
                "GET / HTTP/1.1\nAuthorization: Bearer abc\nCookie: a=1\nAccept: */*\nHost: x\n\nCookie: body";
            MessageData data = new MessageData("key", "https://x/", request, "HTTP/1.1 200 OK\n", 0, null, null);
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        var hits = content[0].headerHits().get(RuleTarget.REQUEST);
        RedactionRule authorization = named(settings, "Authorization credentials");
        RedactionRule cookie = named(settings, "Cookie values");
        assertEquals(java.util.Set.of(authorization), hits.get("authorization"), "a pattern rule, by what it changed");
        assertEquals(java.util.Set.of(cookie), hits.get("COOKIE"), "ignoring case");
        assertFalse(hits.containsKey("Host"));
        assertFalse(hits.containsKey("Accept"), "hidden");
    }

    @Test
    void addsUpWhatARuleDidInEachPart() throws Throwable {
        Settings settings = new Settings();
        RedactionRule rule = RedactionRule.forHeaders(List.of("X-Trace"), RedactionMode.REPLACE);
        settings.redactions.add(rule);
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            MessageData data = new MessageData(
                "k",
                "https://x/",
                "GET / HTTP/1.1\nX-Trace: 1\n",
                "HTTP/1.1 200 OK\nX-Trace: 2\n",
                0,
                null,
                null
            );
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        assertEquals(new RuleStatus(2, null, null), content[0].ruleStatuses().get(rule), "one in each message");
    }

    @Test
    void leavesOutTheMessageNotShownAndWhatItsRulesWouldDo() throws Throwable {
        Settings settings = new Settings();
        settings.messages = MessageMode.REQUEST;
        RedactionRule header = RedactionRule.forHeaders(List.of("X-Trace"), RedactionMode.REPLACE);
        RedactionRule invalid = RedactionRule.create("(", RuleTarget.RESPONSE, RedactionMode.BLUR, MatchMode.REGEX);
        settings.redactions.addAll(List.of(header, invalid));
        MessageData data = new MessageData(
            "k",
            "https://x/",
            "GET / HTTP/1.1\nX-Trace: 1\n",
            "HTTP/1.1 200 OK\nX-Trace: 2\n",
            0,
            null,
            null
        );
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        assertTrue(content[0].requestPane().isVisible());
        assertFalse(content[0].responsePane().isVisible());
        assertEquals(new RuleStatus(1, null, null), content[0].ruleStatuses().get(header), "the request's only");
        assertEquals(null, content[0].ruleStatuses().get(invalid), "nothing to fail on in the screenshot");
        assertFalse(content[0].headerHits().containsKey(RuleTarget.RESPONSE));
        javax.swing.JSplitPane split = (javax.swing.JSplitPane) content[0].requestPane().getParent();
        assertEquals(0, split.getDividerSize(), "no divider beside the message left out");

        onEdt(() -> {
            content[0].showOnly(RuleTarget.RESPONSE);
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        assertFalse(content[0].requestPane().isVisible());
        assertTrue(content[0].responsePane().isVisible(), "the part edited, whichever messages the screenshot shows");
        assertEquals(new RuleStatus(2, null, null), content[0].ruleStatuses().get(header), "every part rendered");
        assertTrue(content[0].ruleStatuses().get(invalid).failed());
        assertEquals(0, split.getDividerSize(), "nor beside a part shown alone");

        onEdt(() -> {
            content[0].showOnly(null);
            settings.messages = MessageMode.BOTH;
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });
        assertTrue(split.getDividerSize() > 0, "between the two messages");
    }

    @Test
    void keepsWhatARuleHidesInTheUrlOutOfTheFileName() throws Throwable {
        Settings settings = new Settings();
        settings.redactions.add(RedactionRule.create("s3cr3t", RuleTarget.URL, RedactionMode.BLUR, MatchMode.STRING));
        for (UrlMode mode : List.of(UrlMode.FULL, UrlMode.PATH, UrlMode.HIDDEN)) {
            settings.url = mode;
            ContentPanel content = rendered("https://x/reset/s3cr3t?id=1", settings);
            MessageView url = content.urlView();
            assertEquals(
                "GET-reset-REDACTED-200.png",
                ImageCapture.fileName(
                    "GET / HTTP/1.1",
                    url.copyText(0, url.text().length()),
                    "HTTP/1.1 200 OK",
                    MessageMode.BOTH
                ),
                mode.label()
            );
        }
    }

    @Test
    void setsTheTextSizeOfTheMessagesAndScalesTheRest() throws Throwable {
        Settings settings = new Settings();
        ContentPanel burp = rendered("https://x/", settings);
        assertEquals(13f, viewOf(burp.requestPane()).getFont().getSize2D(), "Burp's font");
        assertEquals(11f, burp.urlLabel().getFont().getSize2D());

        settings.textSizeMode = it.unlocksecurity.burp.screenshotmode.model.TextSizeMode.CUSTOM;
        settings.textSize = 26;
        ContentPanel custom = rendered("https://x/", settings);
        assertEquals(26f, viewOf(custom.requestPane()).getFont().getSize2D());
        assertEquals(26f, viewOf(custom.responsePane()).getFont().getSize2D());
        assertEquals(26f, custom.urlView().getFont().getSize2D());
        assertEquals(24f, custom.urlLabel().getFont().getSize2D(), "twice the size, like the messages");
    }

    @Test
    void hidesTheLineNumbers() throws Throwable {
        Settings settings = new Settings();
        ContentPanel shown = rendered("https://x/", settings);
        settings.lineNumbers = false;
        ContentPanel hidden = rendered("https://x/", settings);
        for (ContentPanel content : List.of(shown, hidden)) {
            javax.swing.JScrollPane scroll = (javax.swing.JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(
                javax.swing.JScrollPane.class,
                viewOf(content.requestPane())
            );
            boolean numbered = scroll.getRowHeader() != null && scroll.getRowHeader().getView() != null;
            assertEquals(content == shown, numbered);
        }
        assertTrue(
            hidden.requestPane().unwrappedWidth() < shown.requestPane().unwrappedWidth(),
            "fitting the width leaves no room for them"
        );

        onEdt(() -> {
            settings.lineNumbers = true;
            hidden.render(
                new MessageData("key", "https://x/", "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 0, null, null),
                settings,
                Palette.LIGHT,
                FONT,
                FONT,
                null,
                null
            );
        });
        assertEquals(shown.requestPane().unwrappedWidth(), hidden.requestPane().unwrappedWidth(), "shown again");
    }

    private static MessageView viewOf(MessagePane pane) {
        java.util.ArrayDeque<java.awt.Component> queue = new java.util.ArrayDeque<>(List.of(pane));
        while (!queue.isEmpty()) {
            java.awt.Component component = queue.poll();
            if (component instanceof MessageView view) {
                return view;
            }
            if (component instanceof java.awt.Container container) {
                queue.addAll(List.of(container.getComponents()));
            }
        }
        throw new AssertionError("no view");
    }

    private static RedactionRule named(Settings settings, String name) {
        return settings.redactions
            .stream()
            .filter(rule -> rule.name.equals(name))
            .findFirst()
            .orElseThrow();
    }

    private static String renderedUrl(String url, Settings settings) throws Throwable {
        return rendered(url, settings).urlView().text();
    }

    @Test
    void leavesTheTimestampOutWhenBurpDoesNotKnowWhenTheRequestWasSent() {
        MessageData unsent = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", null, null, null, null);
        assertEquals(null, ContentPanel.timestamp(unsent), "not the current time, which would pass for the request's");
        MessageData sent = new MessageData(
            "key",
            "https://x/",
            "GET / HTTP/1.1\n",
            null,
            null,
            null,
            java.time.ZonedDateTime.parse("2026-03-12T10:42:07Z")
        );
        assertTrue(ContentPanel.timestamp(sent).contains("2026"));
    }

    @Test
    void recordsWhichPartsWereTooLongToShowWhole() throws Throwable {
        String body = "{\"a\": \"" + "x".repeat(MessageText.MAX_CHARS) + "\"}";
        String response = MessageText.fromBytes(
            ("HTTP/1.1 200 OK\nContent-Type: application/json\n\n" + body).getBytes(StandardCharsets.UTF_8)
        );
        for (ViewMode view : ViewMode.values()) {
            Settings settings = new Settings();
            settings.view = view;
            ContentPanel[] content = new ContentPanel[1];
            onEdt(() -> {
                content[0] = new ContentPanel();
                MessageData data = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", response, 1, null, null);
                content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
            });
            assertEquals(EnumSet.of(RuleTarget.RESPONSE), content[0].truncated(), view.label());
        }
    }

    @Test
    void saysSoWhenThereIsNoResponse() throws Throwable {
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            MessageData data = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", null, null, null, null);
            content[0].render(data, new Settings(), Palette.LIGHT, FONT, FONT, null, null);
        });
        java.util.List<String> texts = new java.util.ArrayList<>();
        java.util.ArrayDeque<java.awt.Component> queue = new java.util.ArrayDeque<>(List.of(content[0]));
        while (!queue.isEmpty()) {
            java.awt.Component component = queue.poll();
            if (component instanceof javax.swing.JLabel label && label.getParent().getParent() != null) {
                texts.add(label.getText());
            }
            if (component instanceof java.awt.Container container) {
                queue.addAll(List.of(container.getComponents()));
            }
        }
        assertTrue(texts.contains("No response"), "not an empty pane, which reads as an empty response: " + texts);
        assertFalse(content[0].prettyFailed());
    }

    @Test
    void redactsSecretsInTheUrlBarByDefault() throws Throwable {
        assertEquals(
            "/reset?access_token=[REDACTED]&id=1",
            renderedUrl("https://example.com:443/reset?access_token=abc&id=1", BuiltInTemplates.defaults())
        );
    }

    @Test
    void appliesOnlyTheRulesMeantForTheUrlBar() throws Throwable {
        Settings settings = new Settings();
        settings.redactions.add(
            RedactionRule.create("needle", RuleTarget.REQUEST, RedactionMode.REPLACE, MatchMode.STRING)
        );
        assertEquals("https://example.com/needle", renderedUrl("https://example.com/needle", settings));

        settings.redactions.getFirst().targets = EnumSet.of(RuleTarget.URL);
        assertEquals("https://example.com/[REDACTED]", renderedUrl("https://example.com/needle", settings));
    }

    @Test
    void showsOnlyThePathAfterTheRulesRan() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.url = UrlMode.PATH;
        ContentPanel content = rendered("https://example.com:443/reset?access_token=abc&id=1", settings);
        assertEquals("/reset?access_token=[REDACTED]&id=1", content.urlView().text());
        assertEquals("Path", content.urlLabel().getText());
        assertTrue(content.urlBar().isVisible());
    }

    @Test
    void neverShowsTextARedactionCrossingIntoThePathCovered() throws Throwable {
        Settings settings = new Settings();
        settings.url = UrlMode.PATH;
        settings.redactions.add(
            RedactionRule.create("example.com/admin", RuleTarget.URL, RedactionMode.REPLACE, MatchMode.STRING)
        );
        String path = renderedUrl("https://example.com/admin/users?id=1", settings);
        assertEquals("/users?id=1", path);
        assertFalse(path.contains("admin"));
    }

    @Test
    void hidesTheUrlBar() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.url = UrlMode.HIDDEN;
        assertFalse(rendered("https://example.com/", settings).urlBar().isVisible());
    }

    @Test
    void showsAResponseWithoutARequestAlone() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.messages = MessageMode.BOTH;
        MessageData data = new MessageData("key", "https://example.com:443", null, "HTTP/1.1 200 OK\n", 0, null, null);
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, null, null);
        });

        assertFalse(content[0].requestPane().isVisible(), "no \"No request\" placeholder");
        assertTrue(content[0].responsePane().isVisible());
        assertEquals(MessageMode.RESPONSE, ContentPanel.shownMessages(data, settings));
        assertEquals(MessageMode.BOTH, settings.messages, "the settings are left as they are");
    }

    @Test
    void hidesAnEmptyUrlBar() throws Throwable {
        Settings settings = BuiltInTemplates.defaults();
        settings.url = UrlMode.PATH;
        assertFalse(
            rendered("https://example.com:443", settings).urlBar().isVisible(),
            "a response without a request has no path"
        );
        settings.url = UrlMode.FULL;
        assertTrue(rendered("https://example.com:443", settings).urlBar().isVisible(), "but it has a service");
        assertFalse(rendered("", settings).urlBar().isVisible(), "nor, maybe, a service");
    }

    @Test
    void recordsWhatEachRuleDidAcrossRequestResponseAndUrl() throws Throwable {
        Settings settings = new Settings();
        RedactionRule url = RedactionRule.create("abc", RuleTarget.URL, RedactionMode.REPLACE, MatchMode.STRING);
        RedactionRule request = RedactionRule.create("GET", RuleTarget.REQUEST, RedactionMode.BLUR, MatchMode.STRING);
        RedactionRule invalid = RedactionRule.create("(", RuleTarget.RESPONSE, RedactionMode.BLUR, MatchMode.REGEX);
        settings.redactions.addAll(List.of(url, request, invalid));
        ContentPanel content = rendered("https://example.com/?t=abc&u=abc", settings);
        assertEquals(2, content.ruleStatuses().get(url).matches());
        assertEquals(1, content.ruleStatuses().get(request).matches());
        assertTrue(content.ruleStatuses().get(invalid).failed());
    }

    @Test
    void describesRuleStatusesInWords() {
        assertEquals("No matches", SettingsForm.describe(new RuleStatus(0, null, null)));
        assertEquals("1 match", SettingsForm.describe(new RuleStatus(1, null, null)));
        assertEquals("3 matches", SettingsForm.describe(new RuleStatus(3, null, null)));
        assertEquals(
            "⚠ Invalid regex: Unclosed group near index 1",
            SettingsForm.describe(new RuleStatus(0, RuleStatus.Problem.INVALID, "Unclosed group near index 1"))
        );
        assertTrue(
            SettingsForm.describe(new RuleStatus(2, RuleStatus.Problem.STOPPED, null)).startsWith("⚠ Partly applied")
        );
    }

    @Test
    void findsWhereThePathStarts() {
        assertEquals(19, ContentPanel.pathStart("https://example.com/a?b"));
        assertEquals(23, ContentPanel.pathStart("https://example.com:443?q=1"));
        assertEquals(15, ContentPanel.pathStart("http://[::1]:80#top"));
        assertEquals(19, ContentPanel.pathStart("https://example.com"));
        assertEquals(0, ContentPanel.pathStart("/relative"));
    }

    @Test
    void showsTheMessagesInTheChosenFont() throws Throwable {
        Settings settings = new Settings();
        settings.fontFamily = "No Such Font 4242";
        ContentPanel missing = rendered("https://x/", settings);
        assertEquals(FONT, viewOf(missing.requestPane()).getFont(), "a font not installed falls back to Burp's");

        org.junit.jupiter.api.Assumptions.assumeFalse(Fonts.monospaced().isEmpty(), "no monospaced font installed");
        settings.fontFamily = Fonts.monospaced().getFirst();
        ContentPanel chosen = rendered("https://x/", settings);
        for (java.awt.Component view : List.of(viewOf(chosen.requestPane()), chosen.urlView())) {
            assertEquals(settings.fontFamily, view.getFont().getFamily());
            assertEquals(FONT.getSize2D(), view.getFont().getSize2D(), "at Burp's size");
        }
    }

    @Test
    void findsTheDefaultPort() {
        assertEquals("19-23", range(ContentPanel.defaultPortRange("https://example.com:443/a")));
        assertEquals("18-21", range(ContentPanel.defaultPortRange("http://example.com:80?q")));
        assertEquals("19-23", range(ContentPanel.defaultPortRange("HTTPS://example.com:443")));
        assertEquals("13-17", range(ContentPanel.defaultPortRange("https://[::1]:443/")));
        assertEquals("none", range(ContentPanel.defaultPortRange("https://example.com:80/")), "not https's");
        assertEquals("none", range(ContentPanel.defaultPortRange("https://example.com:8443/")));
        assertEquals("none", range(ContentPanel.defaultPortRange("https://example.com/a:443")), "in the path");
        assertEquals("none", range(ContentPanel.defaultPortRange("https://[::443]/")), "inside an IPv6 host");
        assertEquals("none", range(ContentPanel.defaultPortRange("https://example.com")));
        assertEquals("none", range(ContentPanel.defaultPortRange("/relative")));
    }

    private static String range(int[] range) {
        return range == null ? "none" : range[0] + "-" + range[1];
    }

    @Test
    void hidesTheDefaultPortOfTheFullUrl() throws Throwable {
        Settings settings = new Settings();
        assertEquals("https://x:443/a", renderedUrl("https://x:443/a", settings));
        settings.defaultPort = false;
        assertEquals("https://x/a", renderedUrl("https://x:443/a", settings));
        assertEquals("https://x:8443/a", renderedUrl("https://x:8443/a", settings), "another port shows");
        settings.url = UrlMode.PATH;
        assertEquals("/a", renderedUrl("https://x:443/a", settings));
    }

    @Test
    void hidesTheDefaultPortAfterTheRules() throws Throwable {
        Settings settings = new Settings();
        settings.defaultPort = false;
        RedactionRule rule = RedactionRule.create("secret", RuleTarget.URL, RedactionMode.REPLACE, MatchMode.STRING);
        rule.replacementText = "X";
        settings.redactions.add(rule);
        MessageView url = rendered("https://x:443/secret", settings).urlView();
        assertEquals("https://x/X", url.text());
        assertEquals("https://x/X", url.copyText(0, url.text().length()));
    }

    @Test
    void marksTheFooterItemsItsRulesName() throws Throwable {
        Settings settings = new Settings();
        HighlightRule roundTrip = HighlightRule.forFooter(java.util.Set.of(FooterItem.ROUND_TRIP, FooterItem.TIME));
        HighlightRule off = HighlightRule.forFooter(java.util.Set.of(FooterItem.SIZE));
        off.enabled = false;
        settings.highlights.addAll(List.of(roundTrip, off));
        settings.showTimestamp = false;
        MessageData data = new MessageData(
            "key",
            "https://x/",
            "GET / HTTP/1.1\n",
            "HTTP/1.1 200 OK\n",
            1234,
            87L,
            null
        );
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
        });
        FooterLabel time = content[0].footerLabel(FooterItem.TIME);
        FooterLabel size = content[0].footerLabel(FooterItem.SIZE);
        FooterLabel trip = content[0].footerLabel(FooterItem.ROUND_TRIP);
        assertFalse(time.isVisible(), "the timestamp is off");
        assertTrue(size.marks().isEmpty(), "its rule is off");
        assertEquals(List.of(roundTrip), trip.marks());
        assertEquals("87ms", trip.getText());
        assertEquals(1, content[0].ruleStatuses().get(roundTrip).matches(), "only the round trip shows");
        assertFalse(content[0].ruleStatuses().containsKey(off));
    }

    private static String b64(String text) {
        return java.util.Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static ContentPanel renderedMessage(String request, String response, Settings settings) throws Throwable {
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            MessageData data = new MessageData(
                "key",
                "https://x/?q=" + b64("in the url"),
                request,
                response,
                0,
                null,
                null
            );
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.NONE);
        });
        return content[0];
    }

    @Test
    void decodesWhatTheHighlightsMarkInTheScreenshotsOrderOncePerValue() throws Throwable {
        String token = b64("user=alice");
        Settings settings = new Settings();
        HighlightRule pattern = HighlightRule.create("[A-Za-z0-9+/]{12,}={0,2}", RuleTarget.REQUEST, MatchMode.REGEX);
        pattern.targets = EnumSet.of(RuleTarget.URL, RuleTarget.REQUEST, RuleTarget.RESPONSE);
        pattern.decodeMode = DecodeMode.AUTO;
        HighlightRule header = HighlightRule.forHeaders(List.of("X-Token"));
        header.decodeMode = DecodeMode.STEPS;
        header.decodeSteps = List.of(DecodeStep.BASE64);
        settings.highlights.addAll(List.of(pattern, header));
        ContentPanel content = renderedMessage(
            "GET /?a=" + token + "&b=" + token + " HTTP/1.1\nX-Token: " + token + "\n",
            "HTTP/1.1 200 OK\n\n" + b64("in the response"),
            settings
        );
        List<String> shown = content
            .decoded()
            .stream()
            .map(entry -> entry.result().text())
            .toList();
        assertEquals(
            List.of("in the url", "user=alice", "user=alice", "in the response"),
            shown,
            "the screenshot's order, each value once per rule"
        );
        assertEquals(header, content.decoded().get(2).rule());
        assertEquals(token, content.decoded().get(2).encoded(), "the header's value, not its whole line");
        assertTrue(content.decodedPane().isVisible());
        assertEquals(3, content.decodedCounts().get(pattern));
    }

    @Test
    void neverDecodesWhatARedactionHides() throws Throwable {
        String secret = b64("password=hunter2");
        Settings settings = new Settings();
        HighlightRule rule = HighlightRule.create(secret, RuleTarget.REQUEST, MatchMode.STRING);
        rule.decodeMode = DecodeMode.AUTO;
        settings.highlights.add(rule);
        settings.redactions.add(
            RedactionRule.create("hunter", RuleTarget.REQUEST, RedactionMode.REPLACE, MatchMode.STRING)
        );
        settings.redactions.add(
            RedactionRule.create(secret.substring(2, 6), RuleTarget.REQUEST, RedactionMode.REPLACE, MatchMode.STRING)
        );
        ContentPanel content = renderedMessage("GET / HTTP/1.1\nCookie: s=" + secret + "\n", null, settings);
        assertTrue(content.decoded().isEmpty(), "the highlight overlaps a redaction, so it marks nothing");
        assertFalse(content.decodedPane().isVisible());
    }

    @Test
    void hidesThePaneWhenAskedOrWithNothingDecoded() throws Throwable {
        Settings settings = new Settings();
        HighlightRule rule = HighlightRule.create("GET", RuleTarget.REQUEST, MatchMode.STRING);
        rule.decodeMode = DecodeMode.AUTO;
        settings.highlights.add(rule);
        ContentPanel plain = renderedMessage("GET / HTTP/1.1\n", null, settings);
        assertTrue(plain.decoded().isEmpty());
        assertEquals(0, plain.decodedCounts().get(rule), "it marked text, but nothing to decode");
        assertFalse(plain.decodedPane().isVisible());

        rule.regex = b64("hello world");
        settings.decodedLayout = DecodedLayout.HIDDEN;
        ContentPanel hidden = renderedMessage("GET /" + rule.regex + " HTTP/1.1\n", null, settings);
        assertEquals(1, hidden.decoded().size(), "decoded, as the rule's editor shows");
        assertFalse(hidden.decodedPane().isVisible(), "but not in the screenshot");
    }

    @Test
    void splitsTheDecodedValuesUnderEachMessage() throws Throwable {
        Settings settings = new Settings();
        HighlightRule rule = HighlightRule.create("[A-Za-z0-9+/]{12,}={0,2}", RuleTarget.REQUEST, MatchMode.REGEX);
        rule.targets = EnumSet.of(RuleTarget.URL, RuleTarget.REQUEST, RuleTarget.RESPONSE);
        rule.decodeMode = DecodeMode.AUTO;
        settings.highlights.add(rule);
        settings.decodedLayout = DecodedLayout.SPLIT;
        String request = "GET / HTTP/1.1\nX-A: " + b64("in the request") + "\n";
        String response = "HTTP/1.1 200 OK\n\n" + b64("in the response");
        ContentPanel both = renderedMessage(request, response, settings);
        assertFalse(both.decodedPane().isVisible(), "no pane under both messages");
        assertEquals(
            List.of("in the url", "in the request"),
            texts(both.decodedPane(RuleTarget.REQUEST)),
            "the URL bar's values with the request"
        );
        assertEquals(List.of("in the response"), texts(both.decodedPane(RuleTarget.RESPONSE)));
        assertTrue(both.decodedPane(RuleTarget.REQUEST).isVisible());
        assertSame(both.requestPane(), both.decodedPane(RuleTarget.REQUEST).getParent(), "inside the request's pane");
        assertSame(both.responsePane(), both.decodedPane(RuleTarget.RESPONSE).getParent());

        settings.messages = MessageMode.RESPONSE;
        ContentPanel alone = renderedMessage(request, response, settings);
        assertEquals(
            List.of("in the url", "in the response"),
            texts(alone.decodedPane(RuleTarget.RESPONSE)),
            "with the response when it is shown alone"
        );
        assertFalse(alone.decodedPane(RuleTarget.REQUEST).isVisible());

        settings.messages = MessageMode.BOTH;
        settings.decodedLayout = DecodedLayout.STACKED;
        ContentPanel stacked = renderedMessage(request, response, settings);
        assertEquals(List.of("in the url", "in the request", "in the response"), texts(stacked.decodedPane()));
        assertTrue(stacked.decodedPane().isVisible());
        assertFalse(stacked.decodedPane(RuleTarget.REQUEST).isVisible());
        assertFalse(stacked.decodedPane(RuleTarget.RESPONSE).isVisible());
    }

    @Test
    void highlightsInTheDecodedValuesWithoutDecodingThemAgain() throws Throwable {
        Settings settings = new Settings();
        // Base64 of Base64, so that decoding what is marked in the decoded value would give another value.
        String inner = b64("admin");
        HighlightRule decoder = HighlightRule.create(b64(inner), RuleTarget.REQUEST, MatchMode.STRING);
        decoder.decodeSteps = List.of(DecodeStep.BASE64);
        decoder.decodeMode = DecodeMode.STEPS;
        HighlightRule inDecoded = HighlightRule.create(inner, RuleTarget.DECODED, MatchMode.STRING);
        inDecoded.decodeMode = DecodeMode.AUTO;
        settings.highlights.addAll(List.of(decoder, inDecoded));
        ContentPanel content = renderedMessage("GET /" + b64(inner) + " HTTP/1.1\n", null, settings);

        assertEquals(1, content.decoded().size(), "what the highlight marks in a decoded value is never decoded");
        MessageView value = content.decodedPane().values().getFirst();
        assertEquals(inner, value.text());
        assertEquals(
            List.of(new Decorated.Span(0, inner.length(), Decorated.Kind.HIGHLIGHT, Color.YELLOW)),
            value.decorated().spans(Decorated.Kind.HIGHLIGHT)
        );
        assertEquals(new RuleStatus(1, null, null), content.ruleStatuses().get(inDecoded));
        assertEquals(
            new RuleStatus(1, null, null),
            content.ruleStatuses().get(decoder),
            "its match in the request only"
        );
    }

    @Test
    void neverRedactsOrHighlightsAHeaderInTheDecodedValues() {
        RedactionRule redaction = RedactionRule.create(
            "x",
            RuleTarget.DECODED,
            RedactionMode.REPLACE,
            MatchMode.STRING
        );
        assertFalse(redaction.appliesTo(RuleTarget.DECODED), "a hand-edited template can't redact decoded values");
        assertFalse(HighlightRule.forHeaders(List.of("Cookie")).appliesTo(RuleTarget.DECODED));
        assertTrue(HighlightRule.create("x", RuleTarget.DECODED, MatchMode.STRING).appliesTo(RuleTarget.DECODED));
    }

    /** The decoded values a pane shows, in order. */
    private static List<String> texts(DecodedPane pane) {
        return pane.values().stream().map(MessageView::text).toList();
    }

    @Test
    void showsTheFooterUnderAPartOnlyWhenAsked() throws Throwable {
        Settings settings = new Settings();
        MessageData data = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 10, 5L, null);
        ContentPanel[] content = new ContentPanel[1];
        onEdt(() -> {
            content[0] = new ContentPanel();
            content[0].showOnly(RuleTarget.RESPONSE);
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
        });
        assertFalse(content[0].footer().isVisible());
        onEdt(() -> {
            content[0].showFooterWithPart(true);
            content[0].render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
        });
        assertTrue(content[0].footer().isVisible());
    }

    @Test
    void showsTheTextsTypedOverTheFooterOnlyWhereItHasItems() {
        ContentPanel.Footer footer = new ContentPanel.Footer(null, "10 bytes", "5ms");
        ContentPanel.Footer typed = footer.withTexts(
            java.util.Map.of(FooterItem.TIME, "yesterday", FooterItem.ROUND_TRIP, "about 5ms"),
            java.util.Set.of()
        );
        assertEquals(new ContentPanel.Footer(null, "10 bytes", "about 5ms"), typed, "a hidden item stays hidden");
        ContentPanel.Footer added = footer.withTexts(
            java.util.Map.of(FooterItem.TIME, "yesterday"),
            java.util.Set.of(FooterItem.TIME)
        );
        assertEquals(new ContentPanel.Footer("yesterday", "10 bytes", "5ms"), added, "a missing item typed in shows");
    }

    @Test
    void offersToAddOnlyTheItemsTheSettingsShowAndTheMessageLacks() {
        Settings settings = new Settings();
        settings.showTimestamp = true;
        settings.showResponseInfo = true;
        MessageData untimed = new MessageData(
            "k",
            "https://x/",
            "GET / HTTP/1.1\n",
            "HTTP/1.1 200 OK\n",
            10,
            null,
            null
        );
        assertEquals(
            java.util.Set.of(FooterItem.TIME, FooterItem.ROUND_TRIP),
            ContentPanel.Footer.missing(untimed, settings)
        );
        MessageData requestOnly = new MessageData("k", "https://x/", "GET / HTTP/1.1\n", null, null, null, null);
        assertEquals(
            java.util.Set.of(FooterItem.TIME),
            ContentPanel.Footer.missing(requestOnly, settings),
            "no size or round trip without a response"
        );
        settings.showTimestamp = false;
        settings.showResponseInfo = false;
        assertEquals(java.util.Set.of(), ContentPanel.Footer.missing(untimed, settings));
    }

    @Test
    void addsAMissingItemOfTheFooterInPlace() throws Throwable {
        Settings settings = new Settings();
        settings.showTimestamp = true;
        settings.showResponseInfo = false;
        MessageData data = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 10, 5L, null);
        java.util.List<String> typed = new java.util.ArrayList<>();
        onEdt(() -> {
            ContentPanel content = new ContentPanel();
            content.setFooterEditor((item, text) -> typed.add(item.id() + "=" + text));
            content.render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
            assertFalse(content.footer().isVisible());
            assertEquals(null, content.editFooter(FooterItem.TIME), "only an item the message lacks can be added");

            content.setAddableFooter(java.util.Set.of(FooterItem.TIME));
            javax.swing.JTextField field = content.editFooter(FooterItem.TIME);
            assertEquals("", field.getText());
            assertTrue(content.footer().isVisible(), "the footer shows while the item is typed in");
            field.setText("12 Dec 2026, 10:00:00");
            field.postActionEvent();

            content.render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
            javax.swing.JTextField cancelled = content.editFooter(FooterItem.TIME);
            cancelled.getActionMap().get("cancel-edit").actionPerformed(null);
        });
        assertEquals(List.of("time=12 Dec 2026, 10:00:00", "time=null"), typed, "cancelling an addition drops it");
    }

    @Test
    void editsAnItemOfTheFooterInPlace() throws Throwable {
        Settings settings = new Settings();
        MessageData data = new MessageData("key", "https://x/", "GET / HTTP/1.1\n", "HTTP/1.1 200 OK\n", 10, 5L, null);
        java.util.List<String> typed = new java.util.ArrayList<>();
        onEdt(() -> {
            ContentPanel content = new ContentPanel();
            content.render(data, settings, Palette.LIGHT, FONT, FONT, ContentPanel.Footer.of(data, settings));
            assertEquals(null, content.editFooter(FooterItem.SIZE), "not editable without an editor");

            content.setFooterEditor((item, text) -> typed.add(item.id() + "=" + text));
            FooterLabel size = content.footerLabel(FooterItem.SIZE);
            java.awt.Container parent = size.getParent();
            javax.swing.JTextField field = content.editFooter(FooterItem.SIZE);
            assertEquals("10 bytes", field.getText());
            assertSame(parent, field.getParent(), "in place of the item");
            assertEquals(null, size.getParent());
            field.setText("  about 10 bytes ");
            field.postActionEvent();
            assertSame(parent, size.getParent(), "the item is back");
            assertEquals(null, field.getParent());

            javax.swing.JTextField again = content.editFooter(FooterItem.SIZE);
            again.setText("");
            again.postActionEvent();

            javax.swing.JTextField cancelled = content.editFooter(FooterItem.SIZE);
            cancelled.setText("never kept");
            cancelled.getActionMap().get("cancel-edit").actionPerformed(null);
            assertSame(parent, size.getParent());
        });
        assertEquals(List.of("size=about 10 bytes", "size=null"), typed, "trimmed; empty shows the message's own");
    }

    private static void onEdt(Runnable test) throws Throwable {
        try {
            SwingUtilities.invokeAndWait(test);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
