#!/usr/bin/env bash
# buddy-wake (fork 064), offline: a stand-in curl plays Buddy and checks how it is called, a stand-in sleep counts the
# waits. Run by run.sh; exits 1 when a case fails.
set -u
cd "$(dirname "$0")" || exit 2
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin"
# (the interpreter's own path in its first line: Termux has no /usr/bin/env)
{ echo "#!$(command -v bash)"; cat <<'STUB'
all="$*" url= header= noproxy= first=$1
while [ $# -gt 0 ]; do
  case $1 in
    --noproxy) noproxy=$2; shift ;;
    -H) header=$(cat "${2#@}"); shift ;;
    -m|-w|--data-binary) shift ;;
    -*) ;;
    *) url=$1 ;;
  esac
  shift
done
[ "$first" = -q ] && [ "$noproxy" = '*' ] && [ "$url" = http://127.0.0.1:8765/wake ] || { echo bad-call >>"$T/bad"; exit 2; }
case $all in *SECRET*) echo token-in-arguments >>"$T/bad"; exit 2 ;; esac
printf '%s' "$header" >"$T/header"
cat >"$T/body"
echo x >>"$T/calls"
case $FAKE in
  down) exit 7 ;;
  flaky) [ "$(wc -l <"$T/calls")" -gt 2 ] || exit 7; printf 'Queued.\n\n200' ;;
  200) printf 'Queued.\n\n200' ;;
  *) printf 'Refused %s.\n\n%s' "$FAKE" "$FAKE" ;;
esac
STUB
} >"$T/bin/curl"
{ echo "#!$(command -v bash)"; echo 'echo "$*" >>"$T/slept"'; } >"$T/bin/sleep"
chmod +x "$T/bin/curl" "$T/bin/sleep"
export T

failed=0
is() { # is <label> <got> <expected>
  if [ "$2" = "$3" ]; then echo "ok   buddy-wake $1"; else echo "FAIL buddy-wake $1: got '$2', want '$3'"; failed=1; fi
}
wake() { # wake <what Buddy does> <arguments...>: sets $code, $out, $err
  rm -f "$T/calls" "$T/slept" "$T/header" "$T/body" "$T/bad"
  out=$(FAKE=$1 BUDDY_WAKE=${TOKEN-wake-SECRET} BUDDY_WAKE_URL=http://elsewhere/wake PATH="$T/bin:$PATH" \
    bash ../buddy-wake "${@:2}" 2>"$T/err"); code=$?
  err=$(cat "$T/err")
}
calls() { if [ -f "$T/calls" ]; then wc -l <"$T/calls" | tr -d ' '; else echo 0; fi; }

wake 200 'Job 7 ended, exit 0'
is queued "$code/$out/$err" '0/Queued./'
is header "$(cat "$T/header")" 'Authorization: Bearer wake-SECRET'
is body "$(cat "$T/body")" 'Job 7 ended, exit 0'
is call "$(cat "$T/bad" 2>/dev/null)" ''
for c in 403 409; do
  wake $c note
  is "refused-$c" "$code/$out/$err/$(calls)" "1//buddy-wake: Refused $c./1"
done
wake 200
is no-message "$code/$(calls)" 2/0
TOKEN= wake 200 note
is no-token "$code/$(calls)" 2/0
case $err in *schedule_message*) is no-token-says-what yes yes ;; *) is no-token-says-what "$err" schedule_message ;; esac
wake flaky note
is retried "$code/$(calls)" 0/3
wake down note
is unreachable "$code/$(calls)/$(wc -l <"$T/slept" | tr -d ' ')/$err" '3/6/5/buddy-wake: Buddy is not reachable'
exit $failed
