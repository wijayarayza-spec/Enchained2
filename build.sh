#!/usr/bin/env bash
# Builds the plugin JAR (needs JDK 21 + Maven + internet for the Paper API) and regenerates the resource pack.
set -e
cd "$(dirname "$0")"
python3 tools/generate_resourcepack.py
mvn -B clean package
mkdir -p dist
cp target/ElementalChains-*.jar dist/
echo "Done. See dist/"
