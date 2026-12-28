import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/**
 * La tastiera su iPhone (27/11). Luca, con le catture del monitor nutrizionale: aprendo «Registra un pasto» la barra in alto
 * spariva, la pagina passava sotto l'ora e la batteria, e sopra la tastiera c'era la barra nera di iOS con ˄ ˅ ✓.
 *
 * Il controller che prepare.mjs aggiunge ad AppDelegate.swift accorcia la WebView sopra la tastiera, toglie a WebKit le sue
 * risposte alla tastiera (che sposterebbero la pagina lo stesso), toglie la barra dei moduli e dice alla pagina
 * «keyboard-open», che il foglio di stile usa per nascondere le barre in basso. Senza un plugin nuovo: ogni plugin
 * registrato lo chiama qualunque script della pagina (S-035). Lo Swift qui non si compila (niente Xcode): questa prova
 * legge il testo che finisce nel progetto, la build iOS del workflow mobile lo compila.
 */
const prepare = readFileSync(new URL('../scripts/prepare.mjs', import.meta.url), 'utf8');
const literal = prepare.match(/const IOS_BRIDGE = `([\s\S]*?)`;/)?.[1];
// Il testo come lo scrive il modulo: le sequenze del template letterale risolte, come le risolve Node.
const swift = literal === undefined ? '' : new Function('return `' + literal + '`;')();
const css = readFileSync(new URL('../../src/main/resources/static/css/app.css', import.meta.url), 'utf8');

test('il controller accorcia la WebView sopra la tastiera, appena la WebView c\'è', () => {
  assert.ok(swift, 'IOS_BRIDGE è in prepare.mjs');
  assert.match(swift, /^import WebKit$/m);
  const loaded = swift.slice(swift.indexOf('override func capacitorDidLoad()'));
  assert.match(loaded.slice(0, loaded.indexOf('\n    }\n')), /takeTheKeyboard\(\)/, 'si aggancia al caricamento');
  assert.match(swift, /addObserver\(self, selector: #selector\(keyboardWillChange\(_:\)\),\s*name: UIResponder\.keyboardWillChangeFrameNotification/);
  assert.match(swift, /addObserver\(self, selector: #selector\(keyboardWillHide\(_:\)\),\s*name: UIResponder\.keyboardWillHideNotification/);
  assert.match(swift, /frame\.size\.height -= keyboard/);
});

test('WebKit non sposta più la pagina: le sue risposte alla tastiera sono tolte, tutte e quattro', () => {
  assert.match(swift, /center\.removeObserver\(webView, name: name, object: nil\)/);
  for (const name of ['keyboardWillShowNotification', 'keyboardWillHideNotification',
    'keyboardWillChangeFrameNotification', 'keyboardDidChangeFrameNotification']) {
    assert.match(swift, new RegExp(`UIResponder\\.${name}`), name);
  }
});

test('niente barra ˄ ˅ ✓: la vista che riceve la tastiera non ha inputAccessoryView', () => {
  assert.match(swift, /hasPrefix\("WKContent"\)/);
  assert.match(swift, /#selector\(getter: UIResponder\.inputAccessoryView\)/);
  assert.match(swift, /\{ _ in nil \}/);
  assert.match(swift, /object_setClass\(content, subclass\)/);
});

test('la pagina sa della tastiera con una classe, e il foglio di stile la usa con lo stesso nome', () => {
  // Lo Swift riceve \(open): nel template letterale ci vuole \\(open), o Node toglie la barra e resta «(open)».
  assert.match(swift, /classList\.toggle\('keyboard-open', \\\(open\)\)/);
  assert.match(css, /html\.keyboard-open \.bottom-bar,\s*html\.keyboard-open \.bar-glass,\s*html\.keyboard-open \.actions-bar \{ visibility: hidden; \}/);
});
