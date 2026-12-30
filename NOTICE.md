# Notice

This repository contains an independent, unofficial interoperability tool for
save files used by Clash.

The project is not affiliated with, endorsed by, or sponsored by the original
game's developers, publishers, or rightsholders. The name "Clash" is used only
to identify compatibility.

Public source control must not contain retail game executables, libraries,
artwork, audio, manuals, campaign data, original save files, decompiler output,
disassembler databases, memory dumps, or other proprietary game material.

Compatibility documentation may contain factual information needed to read and
write the save format, including offsets, sizes, value ranges, and observed
behavior. Retail-dependent validation must use a lawfully obtained local copy
and keep resulting proprietary artifacts outside the repository.

The desktop reads graphics directly from a user-selected English GOG offline
installer (build 32003) in memory. Public builds and tests do not embed or
download any game files. Keep captures using these graphics private. CI checks
both the source tree and the contents of the Windows archive and JARs before
uploading the portable build.

The World200-compatible landscape generator is adapted from Andrzej Lis's
[Clash HD generator](https://github.com/lisu188/clash-hd/tree/3462096cb11c570896dbab5b9a8221ad109f9146/src/world200).
Its [MIT notice](core/src/main/resources/META-INF/clash-hd-LICENSE.txt) ships
inside the core JAR. The generator creates terrain from a seed without reading
or distributing the game's maps.

Third-party names and trademarks remain the property of their respective
owners.
