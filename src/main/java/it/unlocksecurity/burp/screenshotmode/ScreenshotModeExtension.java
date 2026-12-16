package it.unlocksecurity.burp.screenshotmode;

import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import burp.api.montoya.core.Registration;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.persistence.Preferences;
import burp.api.montoya.ui.Theme;
import burp.api.montoya.ui.hotkey.HotKey;
import burp.api.montoya.ui.hotkey.HotKeyContext;
import burp.api.montoya.ui.hotkey.HotKeyEvent;
import burp.api.montoya.ui.settings.SettingsPanel;
import it.unlocksecurity.burp.screenshotmode.storage.PreferenceStore;
import it.unlocksecurity.burp.screenshotmode.storage.TemplateStore;
import it.unlocksecurity.burp.screenshotmode.ui.Host;
import it.unlocksecurity.burp.screenshotmode.ui.OpenShortcut;
import it.unlocksecurity.burp.screenshotmode.ui.ScreenshotLauncher;
import it.unlocksecurity.burp.screenshotmode.ui.TemplatesTab;
import java.awt.Font;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Renders request/response pairs as report-ready screenshots. */
public final class ScreenshotModeExtension implements BurpExtension {

    static final String NAME = "Screenshot Mode";

    @Override
    public void initialize(MontoyaApi api) {
        api.extension().setName(NAME);

        Preferences preferences = api.persistence().preferences();
        PreferenceStore store = new PreferenceStore() {
            @Override
            public String get(String key) {
                return preferences.getString(key);
            }

            @Override
            public void set(String key, String value) {
                preferences.setString(key, value);
            }
        };

        Host host = new Host(
            () -> api.userInterface().currentEditorFont(),
            () -> {
                Font font = api.userInterface().currentDisplayFont();
                return font != null ? font : UIManager.getFont("Label.font");
            },
            () -> api.userInterface().currentTheme() == Theme.DARK,
            () -> api.userInterface().swingUtils().suiteFrame(),
            api.logging()::logToOutput,
            api.logging()::logToError,
            store
        );

        TemplateStore templates = new TemplateStore(store, api.logging()::logToOutput);
        templates.initialize();
        ScreenshotLauncher launcher = new ScreenshotLauncher(host, templates);
        SentTimes sentTimes = new SentTimes();
        api.http().registerHttpHandler(sentTimes);
        Consumer<HttpRequestResponse> open = requestResponse -> open(api, launcher, sentTimes, requestResponse);

        OpenShortcut shortcut = new OpenShortcut(store);
        HotKeys hotKeys = new HotKeys(api, open);
        hotKeys.register(shortcut.keys());
        shortcut.setRegistrar(hotKeys::change);
        registerTemplatesPanel(api, new TemplatesTab(templates, host, shortcut));
        api.userInterface().registerContextMenuItemsProvider(new ScreenshotContextMenu(open));
        api.extension().registerUnloadingHandler(() -> SwingUtilities.invokeLater(launcher::close));

        api.logging().logToOutput(
            NAME +
                " loaded. Right-click a request and choose Extensions > " +
                NAME +
                " > Screenshot, or press " +
                shortcut.keys() +
                "."
        );
    }

    private static void open(
        MontoyaApi api,
        ScreenshotLauncher launcher,
        SentTimes sentTimes,
        HttpRequestResponse requestResponse
    ) {
        launcher.open(
            () -> BurpMessages.toMessageData(requestResponse, sentTimes, () -> api.proxy().history()),
            error -> reportOpenError(api, error)
        );
    }

    /**
     * The templates are settings, so they live in Burp's settings window. Burp versions predating settings panels
     * get a suite tab instead.
     */
    private static void registerTemplatesPanel(MontoyaApi api, TemplatesTab tab) {
        try {
            api.userInterface().registerSettingsPanel(
                new SettingsPanel() {
                    @Override
                    public JComponent uiComponent() {
                        return tab;
                    }

                    @Override
                    public Set<String> keywords() {
                        return Set.of("Screenshot", "Template", "Redaction", "Highlight");
                    }
                }
            );
        } catch (Throwable e) {
            api.userInterface().registerSuiteTab(NAME, tab);
        }
    }

    /** Logs the error and says so in a dialog: otherwise nothing at all would seem to happen. */
    private static void reportOpenError(MontoyaApi api, Throwable e) {
        api.logging().logToError("Could not open " + NAME + ": " + e);
        String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        Runnable dialog = () ->
            JOptionPane.showMessageDialog(
                api.userInterface().swingUtils().suiteFrame(),
                NAME +
                    " couldn't open this message: " +
                    reason +
                    "\n\nThe details are in the extension's errors (Extensions › Installed › " +
                    NAME +
                    " › Errors).",
                NAME,
                JOptionPane.ERROR_MESSAGE
            );
        if (SwingUtilities.isEventDispatchThread()) {
            dialog.run();
        } else {
            SwingUtilities.invokeLater(dialog);
        }
    }

    /**
     * The hotkey that opens the screenshot window, active in message editors and request tables; Burp versions
     * predating {@link HotKey} only get it in message editors. The user can change it in the settings: Burp can't
     * change a registered hotkey, so the old one is removed and the new one registered.
     */
    private static final class HotKeys {

        private final MontoyaApi api;
        private final Consumer<HttpRequestResponse> open;
        private Registration registration;
        private String keys;

        HotKeys(MontoyaApi api, Consumer<HttpRequestResponse> open) {
            this.api = api;
            this.open = open;
        }

        void register(String keys) {
            try {
                registration = registered(keys);
                this.keys = keys;
            } catch (Throwable e) {
                api.logging().logToError("Could not register the " + keys + " hotkey: " + e);
            }
        }

        /** Puts the old hotkey back when Burp refuses the new one. */
        Optional<String> change(String newKeys) {
            if (registration != null) {
                registration.deregister();
            }
            try {
                registration = registered(newKeys);
                keys = newKeys;
                return Optional.empty();
            } catch (Throwable e) {
                api.logging().logToError("Could not register the " + newKeys + " hotkey: " + e);
                registration = null;
                if (keys != null) {
                    register(keys);
                }
                return Optional.of(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            }
        }

        @SuppressWarnings("deprecation")
        private Registration registered(String keys) {
            try {
                return api.userInterface().registerHotKeyHandler(HotKey.hotKey("Open " + NAME, keys), this::onHotKey);
            } catch (Throwable e) {
                return api
                    .userInterface()
                    .registerHotKeyHandler(HotKeyContext.HTTP_MESSAGE_EDITOR, keys, this::onHotKey);
            }
        }

        private void onHotKey(HotKeyEvent event) {
            ScreenshotContextMenu.target(
                event.messageEditorRequestResponse(),
                event.selectedRequestResponses()
            ).ifPresent(open);
        }
    }
}
