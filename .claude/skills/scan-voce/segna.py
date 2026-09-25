"""Segna voci dello scan e rigenera il memo in docs/lavoro/DA-FARE.md §16.

Uso, dalla radice del repository:
    python3 .claude/skills/scan-voce/segna.py S-037 "nota" [S-038 "nota" ...]
Una nota che comincia con '=' sostituisce la riga di stato intera; altrimenti la voce diventa
CORRETTO (nota), tenendo gravità e verifica. Senza argomenti rigenera solo il memo.

Il memo conta come TheScanMemoIsCurrentTest: una voce è chiusa quando la riga di stato contiene
" · CORRETTO" o " · NON CORREGGO"; tutto il resto è aperto.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SCAN = ROOT / 'docs/lavoro/SCAN-PRODUZIONE.md'
MEMO = ROOT / 'docs/lavoro/DA-FARE.md'
SEVERITIES = ('CRITICO', 'ALTO', 'MEDIO', 'BASSO')


def mark(text, sid, note):
    # La riga di stato intera, fino all'ultimo ** della riga: una nota con un grassetto dentro
    # («**Resta**: …») fermava la lettura al primo, e una nota con = ne riscriveva solo un pezzo.
    entry = re.search(r'^(### ' + re.escape(sid) + r' — .*\n)\*\*(.*)\*\*[ \t]*$', text, re.M)
    if not entry:
        sys.exit(f'{sid}: voce non trovata nel registro')
    status = entry.group(2)
    if note.startswith('='):
        new = note[1:]
    else:
        # Una voce corretta non aspetta piu' nessuno: via anche IN SOSPESO e IN PARTE, o la riga
        # direbbe insieme «aspetta Luca» e «corretta» (S-198, giro 9).
        keep = [p for p in status.split(' · ')
                if not p.startswith(('APERTO', 'CORRETTO', 'IN SOSPESO', 'IN PARTE'))]
        new = ' · '.join(keep) + ' · CORRETTO (' + note + ')'
    return text[:entry.start(2)] + new + text[entry.end(2):]


def memo_block(text):
    count = {s: 0 for s in SEVERITIES}
    count['altre'] = 0
    urgent = []
    for sid, status in re.findall(r'^### (S-\d+) — .*?\n\*\*(.*)\*\*[ \t]*$', text, re.M):
        if ' · CORRETTO' in status or ' · NON CORREGGO' in status:
            continue
        first = status.split(' ', 1)[0]
        severity = first if first in SEVERITIES else 'altre'
        count[severity] += 1
        if severity in ('CRITICO', 'ALTO'):
            urgent.append(sid)
    total = sum(count.values())
    return ('<!-- scan-memo:start -->\n'
            f"**Aperte: {total}** — CRITICO {count['CRITICO']} · ALTO {count['ALTO']} · "
            f"MEDIO {count['MEDIO']} · BASSO {count['BASSO']} · altre {count['altre']}\n"
            f"**Critiche e alte ancora aperte:** {', '.join(urgent) or 'nessuna'}\n"
            '<!-- scan-memo:end -->')


def main(args):
    if len(args) % 2:
        sys.exit('uso: segna.py [S-xxx "nota"]...')
    text = SCAN.read_text(encoding='utf-8')
    for sid, note in zip(args[0::2], args[1::2]):
        text = mark(text, sid, note)
    SCAN.write_text(text, encoding='utf-8')
    block = memo_block(text)
    memo = MEMO.read_text(encoding='utf-8')
    memo = re.sub(r'<!-- scan-memo:start -->.*?<!-- scan-memo:end -->', block, memo, flags=re.S)
    MEMO.write_text(memo, encoding='utf-8')
    print(block)


if __name__ == '__main__':
    main(sys.argv[1:])
