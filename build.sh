#!/bin/sh
# Compile + checks in one go (Git Bash). usage: sh build.sh [version]  (version: also jar it)
set -e
JDK="/c/Program Files/Eclipse Adoptium/jdk-21.0.13.10002-hotspot/bin"
L=C:/Users/Carson/AppData/Roaming/ATLauncher/libraries
rm -rf classes && mkdir classes
MSYS_NO_PATHCONV=1 "$JDK/javac" --release 21 -proc:none -nowarn -cp "lib/mixinextras-neoforge-0.5.5.jar;lib/lambdynamiclights-api-4.8.11+1.21.1-mojmap.jar;$(cat compile-classpath.txt)" -d classes $(find src -name "*.java")
MSYS_NO_PATHCONV=1 "$JDK/java" -cp "classes;$(cat test/minecraft-test-classpath.txt)" test/TrustyCheck.java
# Vanilla targets too: the NeoForge client jar holds the patched Minecraft classes the mixins really meet.
MSYS_NO_PATHCONV=1 "$JDK/java" -cp "classes;$L/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar;$L/org/ow2/asm/asm-tree/9.7/asm-tree-9.7.jar" test/MixinTargetCheck.java C:/Users/Carson/AppData/Roaming/ATLauncher/instances/AIFIX/mods $L/net/neoforged/neoforge/21.1.259/neoforge-21.1.259-client.jar
if [ -n "$1" ]; then "$JDK/jar" --create --file trusty-$1.jar -C classes . -C res . && ls -la trusty-$1.jar; fi
