#!/usr/bin/env bash
# Frame times of a demo's scripted runs on this PC (F3-164, F3-165): plays each run in a window of its own, without
# waiting for the screen, and prints the time per frame, of the processor and of the graphics card, and the memory.
#
#   tools/dev-scripts/desktop-budgets.sh demo-tps [WIDTHxHEIGHT] [LOW|MEDIUM|HIGH] [run ...]
#
# Close other programs that use the graphics card first. Lines go to build/budgets-<demo>.txt too.
set -eu
cd "$(dirname "$0")/../.."
demo=${1:?a demo, such as demo-tps}
size=${2:-2560x1440}
level=${3:-HIGH}
shift $(($# < 3 ? $# : 3))
runs=("$@")
if [ ${#runs[@]} -eq 0 ]; then
  case $demo in
    demo-tps) runs=(tour fight) ;;
    *) runs=(range walk fight) ;;
  esac
fi
mkdir -p build
out=build/budgets-$demo.txt
for run in "${runs[@]}"; do
  echo "$demo $run, $size, $level, $(date +%F)" | tee -a "$out"
  ./gradlew.bat -q --offline ":demos:$demo:desktop:run" "-Drun=$run" "-Dsize=$size" "-Dlevel=$level" 2>&1 \
    | grep -a '\[budgets\]' | sed 's/^.*\[budgets\] /  /' | grep -v '  done' | tee -a "$out"
done
