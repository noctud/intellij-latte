Latte for PhpStorm and IntelliJ IDEA
=========================================
[![JetBrains Marketplace](https://img.shields.io/jetbrains/plugin/v/24218-latte.svg?label=marketplace)](https://plugins.jetbrains.com/plugin/24218-latte)
[![Build](https://img.shields.io/github/actions/workflow/status/noctud/intellij-latte/build.yaml?branch=main)](https://github.com/noctud/intellij-latte/actions)
![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)
[![Discord](https://img.shields.io/badge/discord-join-5865F2?logo=discord&logoColor=white)](https://discord.noctud.dev)

<!-- Plugin description -->
Provides comprehensive support for the [Latte](https://latte.nette.org) templating engine in PhpStorm and IntelliJ IDEA. Includes syntax highlighting, code completion, type-aware references via [{templateType}](https://latte.nette.org/type-system#toc-templatetype), navigation from `{link}` to presenter actions and `{control}` to components, live inspections, refactoring across Latte and PHP files, and configurable custom tags, filters, and functions per project.

If you have any problems with the plugin, [create an issue](https://github.com/noctud/intellij-latte/issues/new/choose) or join the [Noctud Discord](https://discord.noctud.dev).
<!-- Plugin description end -->

![Example](.github/showcase.gif)


Notice
------------
This plugin is a fork of the [original free plugin](https://github.com/nette-intellij/intellij-latte). This fork has been created as another free plugin, since the code completion feature was removed from the original free plugin.


Installation
------------
Settings → Plugins → Browse repositories → Find "Latte" → Install Plugin → Apply


Installation from .jar file
------------
Download the `instrumented.jar` file from the [latest release](https://github.com/noctud/intellij-latte/releases) or the latest successful [GitHub Actions build](https://github.com/noctud/intellij-latte/actions)


Supported Features
------------------

* Syntax highlighting and code completion for PHP in Latte files
* Type-aware references to classes, methods, properties, and constants (via [{templateType}](https://latte.nette.org/type-system#toc-templatetype))
* Link references between `{link}` macros and presenter action methods
* Control component references from `{control}` tags to registered components
* File path references and missing file detection in `{include}` and `{import}` macros
* Refactoring support (rename classes, methods, variables across Latte and PHP)
* Live inspections (undefined variables, unknown classes/methods, deprecated tags, modifier issues, iterable types)
* Code folding, brace matching, and structure view
* Configurable custom tags, filters, functions, and variables per project
* Live templates for common Latte constructs
* Support for `{syntax off}`, `{syntax double}`, and `n:syntax` attributes


Definitions in latte-intellij.xml
------------

The plugin reads every `latte-intellij.xml` in the project and its Composer packages, so a package with a Latte extension can ship one next to its `composer.json`. Files for the old plugin (version 1) still work, and the editor completes and validates the file.

```xml
<latte version="2">
    <tags>
        <tag name="icon" type="UNPAIRED"/>
    </tags>
    <filters>
        <filter name="money" arguments="(string $currency)"/>
    </filters>
    <functions>
        <function name="formatDate" returnType="string" arguments="(\DateTimeInterface $date)"/>
    </functions>
</latte>
```

Nette's own definitions are on when their package is installed (`nette/application`, `nette/forms`, `nette/caching`, `nette/assets`), or when the plugin can't tell.

Exporting custom Latte definitions
------------

[latte-xml-export.php](latte-xml-export.php) writes the tags, filters and functions of your Latte extensions to a `latte-intellij.xml`. Copy it into your project's `bin/` and run it from the project root. It needs PHP 8.0+, `ext-dom` and Latte 3.0.4+ (3.x).

```sh
php bin/latte-xml-export.php --output latte-intellij.xml
```

That works for a Nette application with `App\Bootstrap::boot()->createContainer()` and a registered `LatteFactory`. For other layouts, pass a bootstrap file that returns the configured engine:

```php
<?php
$latte = new Latte\Engine();
$latte->addExtension(new App\Latte\MyExtension());
return $latte;
```

```sh
php bin/latte-xml-export.php --bootstrap bin/latte-export-bootstrap.php --output latte-intellij.xml
```

The IDE picks the file up right away; export again when your extensions change. The script won't replace a file it didn't write, so keep hand-written definitions in a `latte-intellij.xml` of their own, for example in `app/`. It runs your bootstrap, with the same side effects as starting your application, and can't see filters added later, by a loader or a presenter. Tag arguments, optional closing tags and allowed filters can't be inferred. Use `--autoload` for a nonstandard Composer location.

With `--output .idea/latte.xml` it merges into the IDE project settings instead (close the project first; definitions removed from PHP stay until you delete them), and without `--output` it prints them.

Based on [Jakub Vrána's original config generator (#12)](https://github.com/noctud/intellij-latte/pull/12).

Contributing
------------

Bug reports with a small reproducible template are welcome. Please read the [contribution guide](CONTRIBUTING.md) before starting a PR, especially for parser or lexer changes.


Building
------------

```sh
./gradlew build
```

Testing in sandbox IDE
------------

```sh
./gradlew runIde
```
