#!/bin/bash
# Gets the fonts one can choose in Settings, Display, Font. All under the SIL Open Font License. Optional: without
# them the choices are there but show the default font.
# Use: AOSP_ROOT=/path/of/the/tree fonts.sh
set -e
here=$(dirname "$(readlink -f "$0")")
to=${1:-${AOSP_ROOT:?set it to the Android 17 tree}/device/onyx/maxlumi2/fonts/choice}
g=https://raw.githubusercontent.com/google/fonts/main/ofl
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
mkdir -p "$to"
for f in atkinsonhyperlegiblenext/AtkinsonHyperlegibleNext{,-Italic}[wght] literata/Literata{,-Italic}[opsz,wght] sofiasans/SofiaSans{,-Italic}[wght]; do
  name=${f##*/}; curl -fsSL --globoff -o "$tmp/${name%%[*}.ttf" "$g/$f.ttf"
done
curl -fsSL https://github.com/ryanoasis/nerd-fonts/releases/download/v3.5.1/JetBrainsMono.tar.xz |
  tar -xJ -C "$tmp" JetBrainsMonoNerdFont-{Regular,Medium,Bold,Italic}.ttf
(cd "$tmp" && sha256sum --quiet -c "$here/fonts.sha256") || echo "Some fonts are newer than the ones we tried."
cp "$tmp"/*.ttf "$to/"; ls -1 "$to"
