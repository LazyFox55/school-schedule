#!/usr/bin/env bash
set -u
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)" || exit 1
MODE="${1:---check}"
if [[ "$MODE" != --check && "$MODE" != --install ]]; then
  echo 'Использование: bash setup.sh [--check|--install]' >&2
  exit 2
fi
missing=()
check() {
  local name="$1" command="$2"
  if command -v "$command" >/dev/null 2>&1; then
    printf '%s: %s\n' "$name" "$(command -v "$command")"
  else
    printf '%s: отсутствует\n' "$name"
    missing+=("$name")
  fi
}
printf 'Проект: %s\n' "$PROJECT_DIR"
if command -v sw_vers >/dev/null 2>&1; then
  printf 'macOS: %s\n' "$(sw_vers -productVersion)"
else
  echo 'macOS: команда sw_vers недоступна'
  missing+=(macOS)
fi
printf 'Архитектура: %s\n' "$(uname -m)"
check Homebrew brew
check Git git
check Maven mvn
check 'Docker CLI' docker
check Node.js node
check npm npm
if command -v java >/dev/null 2>&1; then
  java_version="$(java -version 2>&1 | head -n 1)"
  printf 'Java: %s\n' "$java_version"
  [[ "$java_version" =~ \"21([.\"]|$) ]] || missing+=('Java 21')
else
  echo 'Java: отсутствует'
  missing+=('Java 21')
fi
if command -v javac >/dev/null 2>&1; then
  printf 'javac: %s\n' "$(javac -version 2>&1)"
else
  missing+=(javac)
fi
if command -v mvn >/dev/null 2>&1; then
  maven_java="$(mvn -version 2>/dev/null | sed -n 's/^Java version: \([^,]*\).*/\1/p' | head -n 1)"
  printf 'Java Maven: %s\n' "$maven_java"
  [[ "$maven_java" == 21* ]] || missing+=('Maven с Java 21')
fi
if [[ -d /Applications/Docker.app ]]; then
  echo 'Docker Desktop: найден'
else
  echo 'Docker Desktop: отсутствует в /Applications'
  missing+=('Docker Desktop')
fi
if command -v docker >/dev/null 2>&1; then
  docker compose version || missing+=('Docker Compose')
  docker info --format 'Docker Engine: {{.ServerVersion}}' || missing+=('Docker Engine')
fi
if (( ${#missing[@]} == 0 )); then
  echo 'Окружение готово'
  exit 0
fi
printf 'Требуют внимания: %s\n' "${missing[*]}"
if [[ "$MODE" == --check ]]; then exit 1; fi
if ! command -v brew >/dev/null 2>&1; then
  echo 'Сначала установите Homebrew по инструкции https://brew.sh/ и повторите скрипт'
  exit 1
fi
install_if_missing() {
  local label="$1" formula="$2"
  if [[ " ${missing[*]} " != *" $label "* ]]; then return; fi
  local answer
  read -r -p "Установить $label через Homebrew? [y/N] " answer
  if [[ "$answer" == y || "$answer" == Y ]]; then
    brew install "$formula" || return 1
  fi
}
install_if_missing Git git || exit 1
install_if_missing Maven maven || exit 1
install_if_missing 'Java 21' openjdk@21 || exit 1
install_if_missing Node.js node || exit 1
if [[ " ${missing[*]} " == *' Docker Desktop '* ]]; then
  read -r -p 'Установить Docker Desktop через Homebrew? [y/N] ' answer
  if [[ "$answer" == y || "$answer" == Y ]]; then
    brew install --cask docker || exit 1
  fi
fi
if [[ " ${missing[*]} " == *' Docker Engine '* ]]; then
  echo 'Запустите Docker Desktop вручную и повторите bash setup.sh --check'
fi
if [[ " ${missing[*]} " == *' Maven с Java 21 '* ]]; then
  echo 'Выберите установленную Java 21 для текущей оболочки и повторите проверку Maven'
fi
bash "$PROJECT_DIR/setup.sh" --check
