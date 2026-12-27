# Flashback compile dependency (optional on 26.3)

Minecraft 26.3 is unobfuscated, so the NeoForge build resolves Flashback 0.50.0
directly from Modrinth Maven by default.

To compile against a local or Connector-patched copy of Flashback instead, place
`Flashback-0.50.0-for-MC26.3.jar` in this directory (ignored by Git), or pass:

    .\gradlew.bat build -PflashbackMappedJar="C:\path\to\Flashback-0.50.0-for-MC26.3.jar"
