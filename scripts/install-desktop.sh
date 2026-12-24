#!/usr/bin/env bash
# Installs the built Linux desktop app for the current user so it shows in the KDE launcher with its icon.
#
#   scripts/install-desktop.sh [APP_DIR]     APP_DIR defaults to the :desktopApp:createReleaseDistributable output
#   scripts/install-desktop.sh --uninstall
#
# Everything lands under $XDG_DATA_HOME (default ~/.local/share): the app in liftlog/app, a launcher in ~/.local/bin/liftlog,
# liftlog.desktop and the icon desktopApp/packaging/liftlog.svg. A plain copy keeps the file times, which the AOT cache
# checks when it loads, so the cache still applies (a Nix store copy resets them and would not).
# On NixOS the app needs libGL, libX11, libfontconfig and libstdc++, which Skiko loads at start. The launcher puts
# them first on LD_LIBRARY_PATH from the pinned nixpkgs of /etc/nixos, plus /run/opengl-driver/lib for the GPU driver.
# Every /nix/store path the app or the launcher uses gets a GC root under liftlog/gcroots, so nix-collect-garbage keeps them.
set -euo pipefail

name=LiftLog
title=LiftLog
id=liftlog
categories='Utility;'
comment='Workout log for fast entry between sets'
# AWT derives WM_CLASS from the main class: com.brainage04.liftlog.MainKt, with dots as dashes.
wm_class=com-brainage04-liftlog-MainKt
# Attributes of the pinned nixpkgs whose lib folders the launcher needs.
lib_attrs=(libglvnd libx11 fontconfig.lib stdenv.cc.cc.lib)

repo=$(cd "$(dirname "$0")/.." && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
dest=$data/$id
launcher=$HOME/.local/bin/$id
entry=$data/applications/$id.desktop
icon=$data/icons/hicolor/scalable/apps/$id.svg

if [[ ${1:-} == --uninstall ]]; then
  # liftlog.json is in the same folder and stays.
  rm -rf -- "$dest/app" "$dest/gcroots" "$launcher" "$entry" "$icon"
  echo "Removed $name. The workout log stays in $dest"
  exit 0
fi

app=${1:-$repo/desktopApp/build/compose/binaries/main-release/app/$name}
[[ -x $app/bin/$name ]] || { echo "install-desktop: $app/bin/$name is not built. Run :desktopApp:createReleaseDistributable first." >&2; exit 1; }

mkdir -p "$dest/gcroots/libs" "$dest/gcroots/refs" "$(dirname "$launcher")" "$(dirname "$entry")" "$(dirname "$icon")"
rsync -a --delete "$app/" "$dest/app/"

# GC roots: one per library attribute, and one per store path found inside the app (the jlink runtime's rpaths and the AOT cache).
rm -f "$dest"/gcroots/libs/* "$dest"/gcroots/refs/*
lib_path=
for attr in "${lib_attrs[@]}"; do
  attr_path=$(nix eval --raw --inputs-from /etc/nixos "nixpkgs#$attr.outPath")
  nix-store --add-root "$dest/gcroots/libs/$attr" --indirect --realise "$attr_path" >/dev/null
  lib_path+=$attr_path/lib:
done
while read -r store_path; do
  [[ -e $store_path ]] || { echo "install-desktop: the app needs $store_path, which this host does not have" >&2; exit 1; }
  nix-store --add-root "$dest/gcroots/refs/$(basename "$store_path")" --indirect --realise "$store_path" >/dev/null
done < <(grep -rhaoE '/nix/store/[0-9a-z]{32}-[A-Za-z0-9+._-]+' "$dest/app" | sort -u)

cat >"$launcher" <<EOF
#!/usr/bin/env bash
export LD_LIBRARY_PATH="${lib_path}/run/opengl-driver/lib\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}"
exec "$dest/app/bin/$name" "\$@"
EOF
chmod +x "$launcher"

cp "$repo/desktopApp/packaging/$id.svg" "$icon"
cat >"$entry" <<EOF
[Desktop Entry]
Type=Application
Name=$title
Comment=$comment
Exec=$launcher
Icon=$id
Terminal=false
Categories=$categories
StartupWMClass=$wm_class
EOF
echo "Installed $name: $entry"
