#!/usr/bin/env bash
# Prima di un commit fatto da Claude Code: compila e lancia le prove veloci - documenti, struttura,
# migrazioni - che girano in secondi e che altrimenti la CI trova rosse dopo il push.
# Nato il 24/09 dal commit f24c5de, che ha portato in CI una prova del memo rossa: la suite non era
# stata lanciata prima. La suite intera resta un passo a mano (skill `rilascio`); qui c'è solo quello
# che costa poco. Uscita 2: il comando si ferma e Claude legge il motivo su stderr. Uscita 0: passa.
set -u
input=$(cat)

# Il comando che sta per partire, non il testo intorno: la prima versione guardava tutto l'input, e
# si fermava su un documento che nominava il commit dentro un heredoc. Vale anche con un comando che lo lancia
# davanti (`timeout`, `env`) o una variabile: il 28/12 due commit scritti cosi' hanno saltato le prove, e una era rossa.
WRAPPED='((timeout|nice|nohup|time|env|command|exec|setsid)([[:space:]]+[^[:space:];&|()]+)*[[:space:]]+|[A-Za-z_][A-Za-z0-9_]*=[^[:space:]]*[[:space:]]+)*'
command=$(printf '%s' "$input" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("command",""))' 2>/dev/null) \
  || command="$input"
if ! printf '%s\n' "$command" | grep -Eq "(^|[;&|({])[[:space:]]*${WRAPPED}git([[:space:]]+-[cC][[:space:]]+[^[:space:]]+)*[[:space:]]+commit([[:space:]]|\$)"; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
if ! command -v mvn >/dev/null 2>&1; then
  echo "prima-del-commit: mvn non c'è, prove veloci saltate" >&2
  exit 0
fi
# Il pom chiede il JDK 21; su una macchina dove il `java` in PATH e' un altro (qui l'11, 03/10) la
# compilazione cadrebbe prima delle prove e il commit si fermerebbe per il motivo sbagliato. Si cerca
# il 21 dove sta di solito, o dove dice JAVA_HOME_21.
if ! java -version 2>&1 | grep -q 'version "21'; then
  for candidate in "${JAVA_HOME_21:-}" "/c/Program Files/Java"/*21* "/c/Program Files/Eclipse Adoptium"/*21*; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/java" ]; then
      export JAVA_HOME="$candidate"
      export PATH="$candidate/bin:$PATH"
      break
    fi
  done
fi
FAST='TheDocsHaveAnIndexTest,AnArchivedDocSaysSoTest,TheRootRulesStayShortTest,TheScanMemoIsCurrentTest'
FAST="$FAST,TheDecisionsHaveASummaryTest"
FAST="$FAST,EveryVariableIsDocumentedTest,TwoMigrationsCannotShareANumberTest"
FAST="$FAST,EveryNewMigrationSetsALockTimeoutTest,NoJavadocIsStackedOnAnotherTest"
FAST="$FAST,TheBeansHaveNoCycleTest,EveryCoachKeepsTheHealthBoundaryTest"
if ! out=$(mvn -o -q test -Dtest="$FAST" -Dsurefire.failIfNoSpecifiedTests=false 2>&1); then
  echo "Commit fermato: la compilazione o le prove veloci sono rosse. Correggi, poi committa." >&2
  printf '%s\n' "$out" | grep -E '<<< FAIL|Expecting|expected:|but was|ERROR\].*\.java' | head -40 >&2
  exit 2
fi
exit 0
