package com.example.reader

object SampleGuideContent {
    const val FILE_NAME = "lexread_quick_start_guide.md"
    const val TITLE = "Welcome to LexRead"
    const val AUTHOR = "Quick-Start Field Guide"

    val MARKDOWN = """
# Welcome to LexRead

Reading becomes an act of **serendipity** when every unfamiliar word opens a quiet doorway instead of breaking your rhythm. LexRead is a *private, offline-first, ad-free* e-book reader built for deep focus.

> Press and hold any word on this page for **1 second** to inspect its contextual definition. A quick tap anywhere toggles the toolbars and Contents navigator.

## How This Reader Works

1. **Import your own library:** Tap the **Import** button on the Library screen to open any `.epub`, `.md`, or `.pdf` file stored on your device.
2. **Customize your sanctuary:** Tap the middle of the page to reveal the toolbar, then open **Appearance** to switch between *Light*, *Dark*, *Sepia*, and *AMOLED* themes—or load any `.ttf` / `.otf` font from storage.
3. **Connect Groq when ready:** Visit the **Settings** tab and paste your personal API key (`gsk_...`) from `console.groq.com/keys`. LexRead sends only the tapped word and its surrounding sentence.

---

## Try Holding Rich Vocabulary

Read the short passage below and press & hold words like **ephemeral**, **palimpsest**, **mellifluous**, or **perspicacious** for 1 full second to try instant lookup:

The city after midnight felt like a *luminous* **palimpsest**, each wet cobblestone reflecting layers of earlier decades. From a half-open café window drifted a **mellifluous** cello refrain, *ephemeral* yet oddly permanent in the quiet air.

A **perspicacious** reader notices that words carry subtle *verisimilitude* only when anchored inside a sentence. Mere dictionary lists are *ubiquitous*, yet true **eloquence** grows from encountering language inside stories that linger in memory.

- **Tenacity:** Steady persistence when exploring challenging non-fiction or classic prose.
- **Labyrinthine:** Intricately twisting arguments, essays, or novels worth slowing down for.
- **Zeitgeist:** The defining mood and intellectual spirit of a particular era.

## Turn Reading Into Recall

Once you save a few words, open the **Vocabulary** tab to search by word or source book, practice with **Flashcards**, or challenge yourself in **Active Recall Fill-in-the-Blank** mode.

```
Tip: Export your saved words anytime as CSV, JSON, or an AnkiDroid-ready .txt deck.
```

Everything you read and save remains **100% local on your device**. Enjoy the quiet page.
""".trimIndent()
}
