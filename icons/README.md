# Phantom Icon Pack

`dev.phantom.iconpack` · [한국어](./KOR.md)

Colored file and folder icons by name and extension, drawn from the [Material Icon Theme](https://github.com/material-extensions/vscode-material-icon-theme) by Philipp Kief (MIT, `src/main/resources/icons/material/LICENSE.md`).

- **Files and folders** get the theme's icons by file name, then extension; source, test and resource roots get their own folder colors. Only the icons of files on screen are loaded.
- **Classes by kind:** Java classes show a cup by kind: class (full cup), abstract class (half-full cup), interface (empty cup), enum (cup with three dots), record (cup with two lines), exception (red cup with !), and annotation (@). Kotlin classes show the Kotlin logo the same way: class (full), abstract or sealed class (half-full), interface (outline), enum (three dots), data class (two lines), object (one dot), and annotation (@ with the Kotlin mark). In the structure view, completion and wherever a class is listed; Java classes keep the platform's static/final marks, and both their visibility.
- **Files as their class:** a Java file, and a Kotlin file that declares one class and nothing else, shows its class's kind where the file is shown: the Project view, the navigation bar, editor tabs, Recent Files and Search Everywhere. Other Kotlin files show the Kotlin logo, a Java file without a class the Java cup.
- A deleted or not yet fetched file in the VCS views keeps its icon.
- **Styles:** Settings | Appearance & Behavior | Phantom Icon Pack chooses how the file and folder icons are drawn, without a restart: **Material (colored)**, the default; **Outline**, a line pictogram per kind (gear, lock, database, braces, branch ...) in the theme's text color with one colored accent, folders as an outline folder with the pictogram as a corner badge; **Minimal**, flat rounded squares (folders: flat folders) with a bold label of at most two letters such as `kt`, `jv` or `jn`. Outline and Minimal are drawn by `tools/generate-style-icons.py` for every Material icon name, taking only each kind's color from it. The class kind icons keep their look in every style.
- **Tool window icons:** with **Restyle tool window icons** (on by default) the stripe buttons (Project, Commit, Git, Pull Requests, Terminal, Run, Debug, Services, Structure, Problems, Bookmarks, TODO, Notifications, Gradle, Maven, Database ...) follow the chosen style too: Material as filled two-tone shapes in its color, Outline in the theme's text color with a colored accent, Minimal as a white pictogram on a colored tile. The plugin swaps the platform icon paths through an `IconPathPatcher`; turning the checkbox off or unloading the plugin brings the platform icons back.

Turn the plugin off to get the platform icons back.

Until 0.3.0 this was bundled with Phantom (`phantom-icons`, id `dev.phantom.icons`). If your Phantom still bundles it, turn **Phantom File Icons** off in Settings → Plugins after installing this one.

**0.3.4**: Kotlin classes show the Kotlin logo by kind, as Java classes show cups since 0.3.3, instead of the circle, hexagon and other shapes: full for a class, half-full for an abstract or sealed class, an outline for an interface, three dots for an enum, two lines for a data class, one dot for an object; annotations keep the @.

**0.3.3**: Java classes show cups by kind instead of the circle, hexagon and other shapes of 0.3.2 (a full cup for a class, half-full for an abstract class, empty for an interface, with dots, lines or ! for an enum, a record or an exception); annotations keep the @, Kotlin classes their shapes. A Java file without a class shows the same cup in red.

**0.3.2**: classes are told apart by shape, not color, and Kotlin joins Java. New kind icons (circle, rounded square, hexagon, @, card, triangle, diamond), Kotlin classes with the Kotlin mark, and files shown by their class's kind instead of the Java cup in a kind's color (0.3.1) or the Kotlin logo.

**0.3.1**: a Java file's cup takes the color of the class it declares, the color of that kind's icon in the structure view, so interfaces, annotations, enums and the rest tell apart in the Project view, editor tabs and the navigation bar. A file with several classes takes the one named as the file.

**0.3.0**: a plugin on the public platform API, outside the Phantom bundle. Java files show the Java cup instead of their class's kind icon, as Kotlin files show the Kotlin logo.

Regenerate the Material icons with `python3 -I tools/generate-material-icons.py ~/.vscode/extensions/pkief.material-icon-theme-<version>`.
