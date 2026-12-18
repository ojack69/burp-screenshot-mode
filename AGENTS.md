# AGENTS.md

This file provides guidance to any AI agent when working with code in this repository.

## What this is

A Burp Suite extension (Montoya API 2026.7, Java 21) that renders request/response pairs as report-ready PNG
screenshots. It **started as a port of Caido's [Screenshot Mode](https://github.com/caido-community/screenshot-mode)
plugin** and has since diverged on purpose, in features (Pretty view, screenshot theme, named capture groups,
template duplication, keyboard shortcuts, ...) and in UI (tabbed settings, Burp-native controls and styling). Caido
is a reference, not a spec: design new behavior for Burp users and follow Burp's conventions, without trying to
match Caido.

It is now an independent project: nothing, the template format included, has to stay compatible with Caido's plugin.
Some classes and comments still point to their Caido/TypeScript origin (`decorations.ts`, `types.ts`, `useCrop`,
"port of ...", "unlike Caido ..."). They are history, not a requirement: don't add new "matches Caido" or "diverges
from Caido" remarks, and drop stale ones when you rewrite the code around them.

## Commands

```bash
./gradlew build                      # compile, test, and produce build/libs/screenshot-mode-<version>.jar (fat jar incl. Gson)
./gradlew test                       # headless; also writes sample screenshots to build/preview/
./gradlew test -PpreviewUi           # also renders the screenshot window + templates panel (needs a desktop session)
./gradlew test --tests '*RuleEngineTest'                   # single test class
./gradlew test --tests '*RuleEngineTest.someMethodName'    # single test method

npm install                          # once: installs Prettier and the husky pre-commit hook (lint-staged)
npm run format                       # format all Java sources
npm run format:check                 # verify formatting
```

Java is formatted with Prettier + `prettier-plugin-java` (120 cols, 4-space indent), not with a Java formatter. The
pre-commit hook reformats staged `.java` files; run `npm run format` after editing so diffs match.

## Commits and releases

Commit messages **must** follow Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`, `refactor:`, `test:`,
`ci:`, ...; `!` or a `BREAKING CHANGE:` footer for breaking changes): a `commit-msg` hook (commitlint) rejects
anything else, and the type decides the next release (`fix` → patch, `feat` → minor, breaking → major, others →
none). Pick the type by user-visible impact, not by the size of the change.

Releases are fully automated (`.github/workflows/release.yml`, semantic-release configured in `.releaserc.json`) on
every push to `main`, which only accepts pull requests from `dev`. The version lives only in git tags: never edit a
version number in `build.gradle.kts` or elsewhere — Gradle reads it from `-PreleaseVersion`, defaulting to
`0.0.0-SNAPSHOT`. GitHub Actions in workflows are pinned to commit SHAs with the version in a trailing comment.

## Working process

Work the way the maintainer does:

1. **One change at a time.** Implement one step, verify it (see below), then stop and present it: what changed and
   why, how it was verified, and a proposed commit message. Wait for approval before committing, and again before
   starting the next step.
2. **Ask instead of guessing** when a request is ambiguous, breaks a guideline below or involves a real trade-off:
   explain it and offer the options, the recommended one first. Don't ask again about the settled decisions below.
3. **Commit only to `dev`.** Never commit to `main`, push or open a pull request unless asked. Stage files by name,
   never with `git add -A` or `git add .`: the maintainer may have files of their own in the working tree. Never
   commit scratch files, renders or harness copies.
4. **Keep each commit to one change.** When a fix grows beyond the step (a bug found while testing, say), say so and
   offer to commit it separately, with its own type.
5. **Commit bodies**, when needed, are plain prose saying what the user gets. A body line starting with `word:` makes
   commitlint warn about a footer: rephrase it.
6. **Report plainly**: what was done and verified, what failed (with the output) and what was left undone. Give the
   absolute path of every render.

Before presenting a step:

- `npm run format`, then `./gradlew build` with every test passing. When Gradle prints nothing useful, count tests and
  failures from `build/test-results/test/*.xml` (attributes `tests`, `failures`, `errors`).
- For a UI change, render it in Burp's light and dark themes with the `render-ui` skill
  ([.agents/skills/render-ui](.agents/skills/render-ui/SKILL.md): a harness that loads Burp's theme from its jar, and
  its instructions), and also at a narrow window and a larger Burp font when the layout changed. Look at the images.
- Update this file where behavior or architecture changed. README.md stays short: a feature gets at most a line
  there, and its details belong in the UI and in this file. Its images in `assets/` (screenshots and the demo GIF)
  are rebuilt with the `readme-assets` skill ([.agents/skills/readme-assets](.agents/skills/readme-assets/SKILL.md)).

Headless test gotchas: `ScreenshotDialog` can't be loaded headless (its static shortcut constant needs a Toolkit), so
put testable logic in `Widgets` or in static nested classes. Headless containers have no peer, so `validate()` does
nothing: lay out with `RenderPreviewTest.layoutTree` (`WrapLayoutTest.layOut` runs it twice, as a window would after a
wrapping row asks for another layout; `WrapLayoutTest.inView` checks a component isn't cut off). Before creating a test
file, check that the name isn't taken.

Swing behaves differently under Burp's look and feel than under plain Swing: Burp shows `<html>` label text as plain
text, for instance. Before reporting a rendering or security issue that depends on Swing, reproduce it with Burp's
look and feel (the `render-ui` harness loads it) or in Burp itself, and say how it was checked.

## UI/UX changes

Before making any UI/UX change, even a small one the user asks for, check it against UI/UX guidelines: Nielsen's
usability heuristics, the conventions of Swing/FlatLaf and of Burp's own UI (which controls Burp uses for the same job),
and accessibility (keyboard access, text contrast of at least 4.5:1, not relying on color or tooltips alone). If the
change violates any of them, don't implement it yet: warn the user, explain which guideline it breaks and why, propose
an alternative that doesn't, and ask which one to implement. Only go ahead directly when nothing is violated.
Update [ACCESSIBILITY.md](ACCESSIBILITY.md) when a change adds or changes a keyboard shortcut, or adds or removes a
known limitation.

Conventions of this UI:

- **Keep it simple**: the simplest design that meets the need, with no options, settings or concepts nobody asked for.
  No warnings or tooltips unless they are needed.
- **Confirmations** have exactly two options, through `Widgets.confirm` / `Widgets.choose`: the safe choice is the
  primary (orange) and default button. No "Don't ask me again".
- **Words, not icons or color alone**: rule status reads "redacted", "Error", "Off"; hidden header rows are muted and
  unchecked; tri-state checkboxes say "Partly shown" as their accessible description; icon-only buttons have an
  accessible name.
- **Names**: the rule target is "URL", the Appearance row is "URL bar".
- **Nothing disappears** in a narrow window or with a larger font: rows wrap (`WrapLayout`; a row of controls in a
  form uses `WrapLayout.formRow`, with no gap before the first one, so it starts where the other fields start), and
  the window and sidebar minimum sizes grow with the font (`Widgets.scaled`). Text is cut with an ellipsis only where
  the full text is also shown elsewhere.
- **No buttons inside table rows**: row actions live in a details panel and the right-click menu, as in Burp.
- **Jumps between tabs** move the focus on purpose and can be undone ("‹ Back to Headers", undo).

## Settled decisions

Decided by the maintainer: build on them, and don't propose the alternatives again.

- Header rules stay minimal: a redaction replaces the whole value, a highlight marks the whole line, with no option to
  pick a part. Defaults that must keep part of a value (the Authorization scheme, the Set-Cookie name and flags) are
  named pattern rules, as those are often the finding.
- The Headers tab only shows or hides headers; every redaction and highlight is a rule of the Rules tab.
- A failed redaction doesn't block Copy or Save: they ask first, in a generic message that never lists rules or regexes.
- The path-only URL bar has no warning or tooltip about the host still showing in `Host`, `Origin` or `Referer`; the
  README notes it.

## Architecture

Package root: `src/main/java/it/unlocksecurity/burp/screenshotmode/`.

**Burp is kept at the edge.** Only the four top-level classes touch the Montoya API:
- `ScreenshotModeExtension` wires everything: adapts Burp preferences into a `PreferenceStore`, builds a `Host`,
  registers the templates panel (`ui.TemplatesTab`) in Burp's settings window, the context menu and the hotkey that
  opens the window (each with a fallback for older Burp versions: a suite tab, a hotkey in message editors only). The
  hotkey is Ctrl+Shift+S unless the user picked another at the top of the templates panel: `ui.OpenShortcut` keeps it
  under `screenshot-mode.hotkey` in Burp's format (Ctrl, optional Alt and Shift, a letter, digit or F1–F12: Burp
  registers Alt-only hotkeys such as Alt+S without an error but never fires them) and asks
  the extension to swap the registration (Burp can't change a registered hotkey: the old one is deregistered and the
  new one registered, the old one put back if Burp refuses it), storing the keys only once Burp took them. Burp puts a
  settings panel in a scroll pane at its preferred height (on a vertical `BoxLayout` page, at `North` of the scroll
  pane's view), so `TemplatesTab` asks for what shows of the scroll pane (`Widgets.viewportFill`): the page scrolls
  only when shorter than the panel's minimum height.
- `BurpMessages` converts `HttpRequestResponse` into the Burp-free `render.MessageData` record, copying out of Burp
  only the part of each message that can be shown (`MessageText.MAX_CHARS`, 300,000 characters). A message cut
  there keeps a Burp-free `render.MessageBytes` over Burp's bytes in `MessageData.requestBytes`/`responseBytes`, so
  the screenshot window's "Show another part…" (`ui.BodyStartDialog`, next to the preview bar's "shortened" note) can
  show its body from a chosen byte: `MessageText.fromBody` reads that part off the EDT and starts it with a
  `… [skipped N bytes]` line and a blank line, standing for a start line without headers, so the header filter, the
  header rules, `HttpSyntax` and the pretty printers all take the rest for a body (Pretty view formats it only when
  its formatter accepts a part). The start of each part lives in `SessionState.bodyStarts`, never in templates or
  undo; the window keeps the message as read (`whole`) for the Headers tab and the file name. Its `key` (SHA-256 of URL + request bytes, read a chunk at a time)
  identifies "the same message" across invocations. A message can have a response and no request: its `requestText`
  is `null`, its URL is the service alone (or empty), its key hashes the response (`responseKey`), and
  the window shows only its response (`ContentPanel.shownMessages`) without changing `Settings.messages`, so Revert,
  template switching and Update template keep working on the template's own choice. Burp leaves the timing details
  out of the messages it hands to a context menu or a hotkey (seen in Community 2026.12.3, Proxy history and Logger
  included), so when they are missing the request time and round trip come from `SentTimes` (Repeater), else from the
  one Proxy history entry (`BurpMessages.proxyEntry`) with the same service, request and response; none when several
  entries or exchanges match, so a screenshot never shows another request's time. It runs off the EDT: `ScreenshotLauncher.open(read, failed)` reads
  the message through `Widgets.inBackground` and opens the window for the latest read only.
- `ScreenshotContextMenu` picks the target message (editor content wins over table selection; a table offers it only
  for one selected row, with a request or a response, for the menu and the hotkey alike).
- `SentTimes`, an `HttpHandler`, times Repeater's requests itself, since Burp keeps no Repeater history the API can
  read: the send time and round trip of its last `CAPACITY` (200) exchanges, by the request and response hashes of
  `BurpMessages.key`/`responseKey`, in memory only; other tools' traffic is passed through after one check. Its round
  trip also counts opening the connection when Burp couldn't reuse one (seen: 317 ms against Burp's 100 on a new
  connection, within 6 ms otherwise), and requests sent before the extension loaded have no time.

Everything else (`model`, `storage`, `render`, `ui`) depends only on plain Java/Swing. `ui.Host` is the record of
suppliers/consumers (fonts, dark theme, owner window, logging, preferences) the UI needs from Burp. This is what lets
tests construct the full UI and render images without Burp — keep new Burp dependencies behind `Host` or
`PreferenceStore`.

**Rendering pipeline** (per message half, in `ui.ContentPanel`; a half that `ContentPanel.shownMessages` leaves out
is not rendered at all, so its rules report nothing):
`MessageText.fromBytes` (UTF-8 with ISO-8859-1 fallback, `\n` line breaks, truncation) →
`pretty.PrettyPrinter.format` (only in Pretty view; runs first so it still sees `Content-Type`; only adds line breaks
and indentation) →
`HeaderFilter.filter` (hides the headers `HeaderVisibility` hides in that message) →
`RuleEngine.apply` (highlights + redactions → `Decorated` text + spans) →
`HttpSyntax.tokenize` → `MessagePane`/`MessageView` paint it with a `Palette`, from `Host.palette(Settings)`: the theme's,
or for the Custom theme its base (`Settings.colorBase`, light or dark) with the colors of `Settings.colors` over it
(`Palette.with`, by `model.ColorRole`; stored in templates only with the Custom theme). Tokens are painted in order,
later ones over earlier: a `BODY` token spans the whole body before its syntax tokens, and `HEADER_VALUE` the value of
each header line.
Rules (`model.Rule`, the base of `HighlightRule` and `RedactionRule`) are of two `RuleType`s: a header rule matches
the value (for highlights, the whole line) of named headers in both messages, found by a linear scan of the header
lines; a pattern rule matches its regex or literal in each of its `targets`. `Rule.appliesTo` decides which rules run
on each part, off rules included. A pattern highlight can keep a single match per part (`HighlightRule.occurrence`, counted from 1, 0 for all,
stored only when set): the preview's "Highlight this occurrence" finds it from the selection, never typed, by mapping
the selection back to the text the rules matched (`Decorated.source` and `sourceOffset`, which follow replace
redactions and the URL bar cuts) and asking `RuleEngine.occurrenceAt`; its card shows it as "Only occurrence N".
A highlight can also mark a match over several rows as one block (`HighlightRule.block`, stored only when set):
`Decorated.Span.block` carries it to `MessageView`, which paints the union of the rows (`RowRects.union`).
A highlight can decode what it marks (`HighlightRule.decodeMode`: Off, Auto, or Steps with `decodeSteps`) into a pane
(`ui.DecodedPane`; Appearance › Decoded, `Settings.decodedLayout`): Stacked puts one pane under the messages, above the
footer, full width in both layouts; Split puts one inside each `MessagePane`, under its text (`MessagePane.setBelow`),
with the URL bar's values under the request, or under the response when it is shown alone, so fitting the height
needs nothing more; a single part shown in the template editor always uses the stacked pane. `ContentPanel` collects the text from the ranges `RuleEngine` reports as painted (the
`HitListener`), so a highlight dropped for overlapping a redaction decodes nothing and the pane never shows what a
redaction hides; decoded text itself is not run through the redactions, which the rule's editor says. Pattern highlights can also
apply to the decoded values (`RuleTarget.DECODED`, offered to highlights only: `Rule.appliesTo` is false for a
redaction there, and for header rules), each value matched on its own, with right-click › Highlight on a selection in
the pane (no other action is offered there). What they mark there is never decoded again: `ContentPanel` runs them
without the `HitListener`, so no decoding is recursive. The template editor shows the pane under the part while such
a rule is open, as for a rule that decodes. A header rule
decodes the header's value; the URL bar only what it shows. Entries follow the screenshot (URL bar, request,
response), each value once per rule. `render.Decoding` does the decoding, Burp-free (Burp's API has no smart decoding,
only single decoders): byte-level steps (URL, Base64, Base64URL, HTML, hex, JWT, gzip, capped), and `auto`, which
peels up to five layers, taking one only when its result is readable UTF-8 (or gzip), so ids that merely look like hex
or Base64 are left alone. In a chain of steps, a URL or HTML step with nothing to decode passes the text through.
Footer rules (`RuleType.FOOTER`, highlights only) mark items of the footer by kind (`model.FooterItem`: time, size,
round trip), whatever their value, so they work in a template; `Rule.appliesTo(RuleTarget)` is false for them and the
engine never sees them. `ContentPanel` shows each item as a `FooterLabel`, which paints the rules naming it as
`MessageView` does, and counts the items each rule marks as its status. The screenshot window lets the
text of a shown item be edited in place (`ContentPanel.setFooterEditor`, `editFooter`: a text field swapped in for the
label on a double-click or right-click › Edit text; Enter or leaving it keeps the text, Esc cancels, empty goes back
to the message's own). An item the settings show but Burp has no value for (`Footer.missing`: the time, or the round
trip of a response) can be typed in: the preview bar offers "Add time" and "Add round trip", which open the same field
in the footer (`ContentPanel.setAddableFooter`), empty with an example as placeholder; empty or Esc drops the item
again. Without a response nothing about it can be added. The texts live in `SessionState.footerTexts`, per message,
never in templates or undo, and `Footer.withTexts` applies them only to items the settings show. Right-click on an item ›
Highlight (`SelectionAction.HIGHLIGHT_FOOTER`) opens the rule already marking it, or adds one; the template editor's
Rules tab shows the footer under the part while a footer rule is open (`TemplatePreview.setFooterWithPart`).
With Appearance › Headers set to Fixed (`Settings.fixedHeaders`), each `MessagePane` keeps its start line, headers and
the blank line after them at the top while the body scrolls, in the preview and the image alike: a `Pinned` copy of the
top of the view (and of its line numbers) sits in the scroll pane's column header (and corner), and the
`PinnedViewport`s never scroll the view or the numbers above those rows. Mouse events on the pinned rows go to the
view at the same coordinates, so selecting and the right-click actions work there; the view's repaints
(`MessageView.setRepaintListener`) repaint the copy. While the body has scrolled away from its start
(`MessagePane.bodyScrolled`), the pinned blank line after the headers shows an ellipsis (`MessagePane.SKIPPED`, in
the muted color), in the preview and the image alike, so lines out of sight aren't taken for the whole body. Headers taller than half the pane, or a message with no body,
pin nothing. `MessagePane.overflow` counts the pinned rows, so Fit to content is unchanged.
The URL bar is a `MessageView` too: `RuleEngine.apply` with the rules that apply to the `URL`, no header filter and no
syntax colors, hidden when it has nothing to show (a response without a request has no path). Path only and the full URL without its
default port (`Settings.defaultPort`, `ContentPanel.defaultPortRange`: `:443` on https, `:80` on http) are cut
after the rules ran (`Decorated.from`, `Decorated.without`), so rules match the same URL whatever the bar shows. The screenshot window tells the
form what the message has (`SettingsForm.setMessageParts`): without a request, Messages shows Response and is disabled,
with Layout; the URL bar choice is disabled only without any URL, since Full URL still shows the service. `RuleEngine.apply` also reports a `RuleStatus` per rule (matches, invalid regex, stopped early), which
`ContentPanel` collects by rule identity: the screenshot window shows it on each rule's line in `ui.RuleList` and
asks before exporting when a redaction failed.
`render.pretty` holds one formatter per body format behind `PrettyPrinter`, its only public class, writing through
`IndentWriter` (lazy line breaks and indentation, output capped at `MessageText.MAX_CHARS`).
`RuleEngine` applies `replace` redactions to the text itself, so all other spans are remapped from source to display
offsets. Regex matching runs against a deadline-checking `CharSequence` to guard the EDT from catastrophic backtracking
in user patterns. Message bodies come from servers under test and are processed on the EDT, so the pretty printers and
`HttpSyntax` scan them by hand in linear time, with the helpers in `render.Scan`: don't run `java.util.regex` patterns
with a repeated group, like `(?:"[^"]*"|[^>])*`, over a body, since they recurse once per character and overflow the
stack on long input. The messages and the URL bar use `Settings.fontFamily` when it is installed (`ui.Fonts`, which lists the
installed monospaced families once, warmed up off the EDT by `ScreenshotLauncher`), else Burp's editor font. Blur has no Swing equivalent: `MessageView` post-processes the affected rows on an offscreen image
(`ui.Blur`, three box-blur passes). The find bar (`ui.FindBar`, under the preview of the screenshot window and of the
template editor) opens from its magnifier button (`FindBar.opener`) and has no shortcut: Burp handles its hotkeys,
Ctrl+F (forward an intercepted request) included, in every window, an extension's too, so such a key never reaches
the window's own bindings. It searches the text as shown (`ContentPanel.searchedViews`: URL bar, request, response; after the
rules) with `render.TextSearch`, which reuses `RuleEngine.findMatches` and its time budget. It marks matches with
`MessageView.showFound`, which `setCaptureMode` hides, so they never reach an image, and searches again after every
render, since a render clears every highlight of the view. `ImageCapture` renders `ContentPanel` at `Settings.scale` and exports PNG to file
or clipboard (custom PNG `DataFlavor`, because macOS converts `imageFlavor` to TIFF). Before either, `ArrowDialog` shows the image to draw
arrows on (`ArrowCanvas`, testable headless; its confirm button is the default, so Enter goes on without drawing).
Each arrow has a color and a size (`ArrowCanvas.Size`: Small, Medium, Large; its line width, with the head in
proportion), picked in the dialog for the arrows drawn next, which start as the last arrow's. Arrows are in screenshot
pixels, before `Settings.scale`, kept in `SessionState` while the screenshot keeps its size,
and drawn on a copy of the image (`ArrowCanvas.compose`); never in templates. Save suggests
`ImageCapture.fileName`, built from the URL bar's `copyText` so what a rule redacts there stays out of the name.
Painting stays on the EDT, but reading the message out of Burp, PNG encoding and every file read or write (Save,
template import/export) run through `Widgets.inBackground`, a `SwingWorker` that reports back on the EDT: the BApp Store rejects file I/O on the EDT.

**State model:**
- `model.Settings` / `Template` are mutable POJOs with explicit `copy()`. `TemplateStore` hands out its own
  instances, which must be treated as read-only — copy `settings` before editing.
- `TemplateStore.templates()` lists the built-in templates (`Template.builtIn`: Defaults, then Empty) before the
  user's own. Built-in templates are never stored, updated or deleted; any template, built-in included, can be the
  default (★), and deleting the default one makes Defaults the default. Names are unique ignoring case and surrounding
  spaces, built-in names included (`TemplateStore.templateNamed`): create and rename refuse a taken name, the editor
  and Save as new… say so and disable saving (`TemplatesTab.nameProblem`), and import renames a clash to
  "name (imported)" (`freeName`, also used for Duplicate's "name (copy)"). Import and export go through
  `ui.TemplatePicker`, a checkbox list of the file's or the user's templates; for import it shows the names
  `TemplateStore.importNames` would give the ticked ones, the same names `importTemplates` then uses. New templates start from a built-in one
  ("Based on" in the editor) or duplicate any template.
- `Settings.basedOn` is that built-in **parent** (only built-in templates are parents; `null` is Empty, which hides
  nothing). In memory `Settings.headers` always holds the effective headers. `TemplateCodec` stores only
  `HeaderVisibility.changesFrom` the parent's headers and reads them back `over` the parent's, so the headers a
  template doesn't change follow its parent when a release changes it. Rules and appearance are copied once and never
  inherited. Copies and duplicates keep the parent. Each settings tab ends with "Based on …" and a Restore defaults
  that always takes the parent's settings (never Defaults by name, so a future built-in template works too): Rules
  adds the missing rules (`Settings.missing`, matched by name, so built-in rules must be named) or replaces them all
  along with the style of new highlights,
  Headers drops the header changes, Appearance copies the parent's (`Settings.copyAppearance`). All ask first
  (`Widgets.confirm`/`choose`: two options, the safe one primary and default).
- Enums implement `model.Labeled`: `id()` is the stable id written to saved templates and exports, `label()` is UI
  text. Never change an existing `id()`.
- `ScreenshotLauncher` keeps one dialog open at a time and an LRU (50) of per-message `SessionState` (settings copy,
  template id, split ratio). Edits in the screenshot window affect only that session until the user explicitly
  updates/saves a template. The split ratio moves with the divider, or back to even with "Split evenly"
  (`ContentPanel.splitEvenly`: a double-click on the divider, or the messages' right-click menu), which is offered only
  where fitting to the content doesn't set the split (`ContentPanel.canSplitEvenly`: Fit to content sets the width
  side by side, the height stacked).
- `Settings.newHighlightMode`, `newHighlightColor` and `newHighlightBlock` (One block across lines, shown and applied
  with Rectangle only), set in the "New highlights" row at the top of the Rules tab's highlights, are the style every
  new highlight starts with (`Settings.styleNew`, applied by `SettingsForm` wherever
  a highlight is added: +, the preview's right-click menu, the Headers tab). Stored in templates as `newHighlight`
  only when not the default (Highlight + underline, yellow).
- A highlight's style (`HighlightMode`) is Highlight (a translucent fill, id `fill`), Highlight + underline (id
  `highlight`, the only style before the others, kept as the default because a light fill alone is faint),
  Underline or Rectangle. `RuleEngine.kind` turns it into a `Decorated.Kind`, which `MessageView.RulePainter.mark`
  paints for the messages, the URL bar and the decoded values, and `FooterLabel` for the footer.
- `SettingsForm` mutates a `Settings` in place, in three tabs (Rules, Headers, Appearance), and is the sidebar of both
  the screenshot window and the template editor in `TemplatesTab`, which share its preview right-click actions
  (`onSelectionAction`). `TemplateCodec.sameSettings` (comparison of the stored form) drives the "Modified"/"Unsaved"
  state of both.
- The template editor previews `ui.TemplatePreview`: the sample message (`storage/sample-message.json`, read by
  `storage.SampleMessage`; something for every rule of Defaults to match, and a request time for the footer), edited in place and kept in memory by
  `TemplatesTab` (`TemplatePreview.Sample`), never stored. With the Rules and Headers tabs it shows one part beside its
  source (`ContentPanel.showOnly`), side by side, stacked or in two tabs (`TemplatePreview.Arrangement`, the icons of
  Burp's Repeater, kept under `screenshot-mode.sampleLayout`); with Appearance, the whole screenshot. It renders with the same `ContentPanel` as
  the screenshot window and feeds the form the rule statuses and header hits of the one-part panel (it renders every
  part, whichever messages the template shows) and the sample's headers.
- Undo/redo: the screenshot window and the template editor each own a `ui.SettingsHistory` of `Settings` snapshots,
  told of every change through the form's `onChange` (a no-op change is no step; typing in a text field is one step,
  taken when it pauses). Undo restores the snapshot **in place** (`Settings.copyFrom`, which keeps the rule lists that
  `RuleList` holds) and calls `SettingsForm.reload(before)`, which refreshes every tab without rebuilding the form and
  shows the tab and the rule that changed. Changes made outside the form (preview right-click, Revert, dragging the
  height handle, recorded once when the drag ends) call `record()`; switching template calls `reset()`. History lives
  as long as the window or editor, not in `SessionState`.

**Persistence:** `TemplateStore` saves the user's templates (not the built-in ones) as one JSON string under the Burp
preference key `screenshot-mode.templates`; exports leave the built-in ones out too. If that value can't be read at
startup, it is copied to `screenshot-mode.templates.unreadable` before the store starts with the built-in templates
only, and the templates panel offers to export the copy. Window state is not part of templates: the screenshot window keeps
its bounds and sidebar width under `screenshot-mode.window` and `screenshot-mode.sidebarWidth`, saved when it closes
and ignored if the bounds no longer fit on a screen, and the template editor its preview layout under
`screenshot-mode.sampleLayout`. `TemplateCodec` reads/writes the JSON storage format (current `VERSION = 3`) and
migrates v2, v1 and unversioned v0 payloads; the same codec handles template import/export. The built-in templates are
`storage/built-in-templates.json` in `src/main/resources`, an ordinary template export read by
`storage.BuiltInTemplates` at every start, so each release ships its own: edit the default hidden headers and rules
there (in Defaults), never change the built-in ids, and update the file whenever `VERSION` changes
(`BuiltInTemplatesTest` fails otherwise). Optional settings fields
(`theme`, `colors`, `view`, `url`, `defaultPort`, `height`, `text`, `font`, `scale`, `messages`, `lineNumbers`, `fixedHeaders`, `basedOn`,
`newHighlight`, `requestBodyColors`, `responseBodyColors`, `decoded`; a highlight's `decode`; one `bodyColors`
before, read for both) default sensibly
when missing; a `basedOn` this release doesn't ship reads as
none, with the stored headers taken as the template's own. Any schema change must keep loading the templates users already saved
or exported: bump `VERSION` with a migration when needed, and keep the migration chain working (covered by
`TemplateCodecTest`). Templates saved before version 3 have their exact copies of the old default redactions replaced
by the named rules of the current Defaults (`storage.LegacyDefaults`); rules the user edited are kept as they are.

The Headers tab only shows or hides headers: every redaction and highlight is a rule of the Rules tab. A header row
says which rules redact or highlight it: the header rules naming it, and the rules that changed its line in the message
on screen (`ContentPanel.headerHits`). Its actions open that rule, or add a header rule, through `HeadersTab.Links`.

**Header catalog:** `storage/header-catalog.json` (read by `storage.HeaderCatalogFile` into a `model.HeaderCatalog`)
lists the known headers in groups, with the messages each is used in and where it is defined. It is reference data,
read at every start and never stored in templates: templates only store `HeaderVisibility`, i.e. hidden groups by id
and per-header settings by name (changes from a parent also store shown groups), so a release can add headers to a
group and every template follows. Never change or
reuse a group `id`. Header settings that repeat their group's are dropped, so equal choices store the same; headers
the catalog doesn't know are kept even when shown. The v2-to-v3 migration needs the catalog: a group whose headers
were all hidden becomes a hidden group.
  