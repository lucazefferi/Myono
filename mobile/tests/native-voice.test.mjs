import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const nativeVoice = require('../../src/main/resources/static/js/native-voice.js');

/*
 * La voce del telefono nell'app Android (25/11, Luca: «implementa la chat vocale anche su app android»). La WebView non
 * ha il riconoscimento della voce del browser: ascolta e legge il pezzo nativo, e native-voice.js gli mette davanti le stesse due
 * cose che il browser da' alla pagina, cosi' il modulo del microfono di app.js non cambia. Qui il ponte gira davvero, con
 * un pezzo nativo e un orologio finti; il Kotlin, che qui non si compila, si legge dal sorgente in fondo.
 */

/** Un orologio che avanza quando lo dice la prova. */
function clock() {
  let now = 0;
  let next = 1;
  const timers = new Map();
  return {
    setInterval(fn, every) { timers.set(next, { fn, every, at: now + every }); return next++; },
    setTimeout(fn, after) { timers.set(next, { fn, every: 0, at: now + after }); return next++; },
    clearInterval(id) { timers.delete(id); },
    /** Avanza di ms, un passo da 50 alla volta, lasciando girare le promesse fra un passo e l'altro. */
    async forward(ms) {
      for (let end = now + ms; now < end;) {
        now += 50;
        for (const [id, timer] of [...timers]) {
          if (timers.has(id) && timer.at <= now) {
            if (timer.every) timer.at = now + timer.every; else timers.delete(id);
            timer.fn();
          }
        }
        await new Promise(resolve => setImmediate(resolve));
      }
    },
    get running() { return timers.size; }
  };
}

/** Un pezzo nativo finto: tiene lo stato come Voice.kt, e conta quello che gli si chiede. */
function phone() {
  const native = {
    state: 'idle', partial: '', final: '', error: '', calls: [], said: [], speaking: null, refuse: null,
    voiceStart(options) {
      native.calls.push(['voiceStart', options.lang]);
      if (native.refuse) return Promise.reject({ code: native.refuse });
      Object.assign(native, { state: 'listening', partial: '', final: '', error: '' });
      return Promise.resolve({ listening: true });
    },
    voicePoll() {
      return Promise.resolve({ state: native.state, partial: native.partial, final: native.final, error: native.error });
    },
    voiceStop(options) {
      native.calls.push(['voiceStop', !!options.abort]);
      if (options.abort && native.state === 'listening') native.state = 'idle';
      return Promise.resolve();
    },
    speak(options) {
      native.said.push(options.text);
      return new Promise(resolve => { native.speaking = resolve; });
    },
    speakStop() {
      native.calls.push(['speakStop']);
      if (native.speaking) native.speaking({ done: false });
      native.speaking = null;
      return Promise.resolve();
    }
  };
  return native;
}

/** Un riconoscimento con gli ascolti del modulo del microfono, che scrive quello che sente in un elenco. */
function listening(bridge, events) {
  const recognition = new bridge.Recognition();
  recognition.lang = 'it-IT';
  for (const name of ['start', 'result', 'error', 'end']) {
    recognition.addEventListener(name, event => {
      if (name === 'result') {
        const one = event.results[event.resultIndex];
        events.push(`${one.isFinal ? 'final' : 'partial'}:${one[0].transcript}`);
      } else {
        events.push(name === 'error' ? `error:${event.error}` : name);
      }
    });
  }
  return recognition;
}

test('the bridge is there only where the phone has all five methods: an app built before has none', () => {
  const whole = { voiceStart() {}, voicePoll() {}, voiceStop() {}, speak() {}, speakStop() {} };
  assert.equal(nativeVoice.nativePlugin({ Plugins: { MyonoHealth: whole } }), whole);
  assert.equal(nativeVoice.nativePlugin({ Plugins: { MyonoHealth: { keepScreenOn() {}, haptic() {} } } }), null, 'un\'app di prima');
  assert.equal(nativeVoice.nativePlugin({ Plugins: { MyonoHealth: { ...whole, speakStop: undefined } } }), null, 'un metodo che manca');
  assert.equal(nativeVoice.nativePlugin({ Plugins: {} }), null);
  assert.equal(nativeVoice.nativePlugin(undefined), null, 'il browser');
});

test('a sentence is heard as the browser would tell it: start, the words while they come, the final ones, end', async () => {
  const native = phone(), time = clock(), events = [];
  const recognition = listening(nativeVoice.create(native, time), events);

  recognition.start();
  await time.forward(200);
  assert.deepEqual(native.calls[0], ['voiceStart', 'it-IT']);
  native.partial = 'come sto';
  await time.forward(200);
  native.partial = 'come sto andando';
  await time.forward(200);
  await time.forward(400); // niente di nuovo: lo stesso testo non si ripete
  Object.assign(native, { state: 'ended', final: 'come sto andando questa settimana' });
  await time.forward(200);

  assert.deepEqual(events, ['start', 'partial:come sto', 'partial:come sto andando',
    'final:come sto andando questa settimana', 'end']);
  assert.equal(time.running, 0, 'finita la frase nessuno chiede piu\' niente al telefono');
});

test('starting twice throws like the browser, and after the end it starts again', async () => {
  const native = phone(), time = clock(), events = [];
  const recognition = listening(nativeVoice.create(native, time), events);

  recognition.start();
  assert.throws(() => recognition.start(), { name: 'InvalidStateError' });
  await time.forward(200);
  native.state = 'ended';
  await time.forward(200);
  recognition.start();
  await time.forward(200);
  assert.deepEqual(events, ['start', 'end', 'start']);
});

test('abort closes at once, inside the call, and nothing heard afterwards is written', async () => {
  const native = phone(), time = clock(), events = [];
  const recognition = listening(nativeVoice.create(native, time), events);

  recognition.start();
  await time.forward(200);
  native.partial = 'questa era la risposta del coach';
  recognition.abort();
  assert.deepEqual(events, ['start', 'error:aborted', 'end'], 'dentro alla chiamata: chi riapre subito non trova la chiusura di prima in mezzo');
  assert.deepEqual(native.calls.at(-1), ['voiceStop', true]);
  await time.forward(600);
  assert.deepEqual(events, ['start', 'error:aborted', 'end']);

  // E si riapre nella stessa mossa, senza lanciare: la sessione di prima e' chiusa davvero.
  recognition.start();
  await time.forward(200);
  assert.equal(events.at(-1), 'start');
});

test('stop keeps the last words; with nothing said it is an end, not an error; and it never waits for ever', async () => {
  const native = phone(), time = clock(), events = [];
  const bridge = nativeVoice.create(native, time);

  const said = listening(bridge, events);
  said.start();
  await time.forward(200);
  native.partial = 'mi fa male';
  await time.forward(200);
  said.stop();
  assert.deepEqual(native.calls.at(-1), ['voiceStop', false]);
  Object.assign(native, { state: 'ended', final: 'mi fa male il ginocchio' });
  await time.forward(200);
  assert.deepEqual(events, ['start', 'partial:mi fa male', 'final:mi fa male il ginocchio', 'end']);

  events.length = 0;
  const silent = listening(bridge, events);
  silent.start();
  await time.forward(200);
  silent.stop();
  Object.assign(native, { state: 'error', error: 'no-speech' });
  await time.forward(200);
  assert.deepEqual(events, ['start', 'end'], 'fermato da noi senza parole: finito, senza «non ho sentito nulla»');

  events.length = 0;
  const stuck = listening(bridge, events);
  stuck.start();
  await time.forward(200);
  stuck.stop(); // e il telefono resta su "listening" per sempre
  await time.forward(nativeVoice.POLL_MS * (nativeVoice.POLLS_AFTER_STOP + 4));
  assert.deepEqual(events, ['start', 'end']);
  assert.equal(time.running, 0);
  assert.deepEqual(native.calls.at(-1), ['voiceStop', true], 'e il telefono si chiude con lei: non resta ad ascoltare da solo');
});

test('a refusal and an error carry the names the microphone module reads', async () => {
  // UNAVAILABLE: il telefono non ha un riconoscitore. Non e' un permesso negato, e non deve dirlo: un nome che il
  // modulo non conosce diventa la frase di ogni altro guasto.
  for (const [code, name] of [['PERMISSION', 'not-allowed'], ['UNAVAILABLE', 'unavailable'],
    ['ORIGIN', 'service-not-allowed'], ['BUSY', 'aborted'], ['ABORTED', 'aborted']]) {
    const native = phone(), time = clock(), events = [];
    native.refuse = code;
    listening(nativeVoice.create(native, time), events).start();
    await time.forward(200);
    assert.deepEqual(events, [`error:${name}`, 'end'], code);
  }
  const native = phone(), time = clock(), events = [];
  listening(nativeVoice.create(native, time), events).start();
  await time.forward(200);
  Object.assign(native, { state: 'error', error: 'no-speech' });
  await time.forward(200);
  assert.deepEqual(events, ['start', 'error:no-speech', 'end'], 'nessuno ha parlato: come nel browser');

  const gone = phone(), later = clock(), seen = [];
  listening(nativeVoice.create(gone, later), seen).start();
  await later.forward(200);
  gone.state = 'idle'; // l'app e' andata dietro, e il telefono ha lasciato il microfono
  await later.forward(200);
  assert.deepEqual(seen, ['start', 'error:aborted', 'end']);
});

test('closed while Android was asking for the microphone, the phone is told to stop when it finally starts', async () => {
  const native = phone(), time = clock(), events = [];
  let allow;
  native.voiceStart = options => {
    native.calls.push(['voiceStart', options.lang]);
    return new Promise(resolve => { allow = () => { native.state = 'listening'; resolve({ listening: true }); }; });
  };
  const recognition = listening(nativeVoice.create(native, time), events);

  recognition.start(); // il telefono mostra «Consentire a Myono di registrare audio?»
  await time.forward(200);
  recognition.abort(); // il dito e' scivolato via dal microfono, o la pagina e' cambiata
  assert.deepEqual(events, ['error:aborted', 'end']);
  allow(); // «Consenti», dopo
  await time.forward(300);

  assert.deepEqual(native.calls.filter(call => call[0] === 'voiceStop'), [['voiceStop', true], ['voiceStop', true]],
    'la seconda e\' quella che conta: senza, il telefono ascoltava una frase per una pagina che aveva gia\' smesso');
  assert.deepEqual(events, ['error:aborted', 'end'], 'e la sessione chiusa non riceve un «start»');
  assert.equal(time.running, 0);
});

test('the property handlers work too: the meal box writes onresult, not addEventListener', async () => {
  const native = phone(), time = clock(), events = [];
  const recognition = new (nativeVoice.create(native, time).Recognition)();
  recognition.onstart = () => events.push('start');
  recognition.onresult = event => events.push(event.results[0][0].transcript);
  recognition.onend = () => events.push('end');
  recognition.start();
  await time.forward(200);
  Object.assign(native, { state: 'ended', final: 'pasta al pomodoro' });
  await time.forward(200);
  assert.deepEqual(events, ['start', 'pasta al pomodoro', 'end']);
});

test('sentences are read one after the other, and the last one says when it has finished', async () => {
  const native = phone(), time = clock(), done = [];
  const { synthesis, Utterance } = nativeVoice.create(native, time);

  const mute = new Utterance(' ');
  mute.volume = 0;
  synthesis.speak(mute); // la frase muta che apre la sintesi nel browser: al telefono non va
  const first = new Utterance('Bene: tre sedute su tre.');
  first.lang = 'it-IT';
  const last = new Utterance('Vuoi che guardiamo domani?');
  last.onend = () => done.push('end');
  last.onerror = () => done.push('error');
  synthesis.speak(first);
  synthesis.speak(last);
  await time.forward(100);

  assert.deepEqual(native.said, ['Bene: tre sedute su tre.'], 'una alla volta');
  native.speaking({ done: true });
  await time.forward(100);
  assert.deepEqual(native.said, ['Bene: tre sedute su tre.', 'Vuoi che guardiamo domani?']);
  assert.deepEqual(done, []);
  native.speaking({ done: true });
  await time.forward(100);
  assert.deepEqual(done, ['end']);
});

test('cancel silences the phone and forgets the queue: no sentence cut short says it has finished', async () => {
  const native = phone(), time = clock(), done = [];
  const { synthesis, Utterance } = nativeVoice.create(native, time);
  for (const text of ['Prima frase.', 'Seconda frase.']) {
    const sentence = new Utterance(text);
    sentence.onend = () => done.push(`end:${text}`);
    sentence.onerror = () => done.push(`error:${text}`);
    synthesis.speak(sentence);
  }
  await time.forward(100);
  synthesis.cancel();
  await time.forward(200);

  assert.deepEqual(native.calls.at(-1), ['speakStop']);
  assert.deepEqual(native.said, ['Prima frase.'], 'la seconda non parte');
  assert.deepEqual(done, [], 'chi ha chiesto di tacere decide da se\' cosa fare dopo');

  // E dopo si puo' parlare di nuovo.
  const again = new Utterance('Di nuovo.');
  again.onend = () => done.push('end:again');
  synthesis.speak(again);
  await time.forward(100);
  native.speaking({ done: true });
  await time.forward(100);
  assert.deepEqual(done, ['end:again']);
});

test('a sentence the phone did not finish stops the ones in the queue, and the reader is told once', async () => {
  const native = phone(), time = clock(), done = [];
  const { synthesis, Utterance } = nativeVoice.create(native, time);
  const first = new Utterance('Prima frase.');
  const last = new Utterance('Ultima frase.');
  last.onend = () => done.push('end');
  last.onerror = () => done.push('error');
  synthesis.speak(first);
  synthesis.speak(new Utterance('Seconda frase.'));
  synthesis.speak(last);
  await time.forward(100);
  native.speaking({ done: false }); // l'app e' andata dietro: il telefono ha fatto tacere la voce
  await time.forward(200);

  assert.deepEqual(native.said, ['Prima frase.'], 'il resto non si legge da dietro');
  assert.deepEqual(done, ['error'], 'chi aspettava la fine della lettura lo sa, una volta');
});

test('a voice that fails still lets the conversation go on', async () => {
  const native = phone(), time = clock(), done = [];
  native.speak = () => Promise.reject(new Error('no engine'));
  const { synthesis, Utterance } = nativeVoice.create(native, time);
  const sentence = new Utterance('Non si sente.');
  sentence.onend = () => done.push('end');
  sentence.onerror = () => done.push('error');
  synthesis.speak(sentence);
  await time.forward(100);
  assert.deepEqual(done, ['error']);
});

/*
 * Il pezzo nativo, dal sorgente: qui il Kotlin non si compila (lo compila il workflow «Mobile validation» a ogni pull
 * request che tocca mobile/), ma le regole che non devono cambiare si leggono.
 */
const manifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8').replace(/<!--[\s\S]*?-->/g, '');
const kotlin = readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8');
const voiceKt = readFileSync('health-plugin/android/src/main/java/app/myono/health/Voice.kt', 'utf8');

test('Android declares the microphone, does not require one, and may look for the recogniser and the voice', () => {
  assert.match(manifest, /<uses-permission android:name="android\.permission\.RECORD_AUDIO" \/>/);
  assert.match(manifest, /android:name="android\.hardware\.microphone" android:required="false"/);
  assert.match(manifest, /<intent><action android:name="android\.speech\.RecognitionService" \/><\/intent>/);
  assert.match(manifest, /<intent><action android:name="android\.intent\.action\.TTS_SERVICE" \/><\/intent>/);
  assert.match(manifest, /<package android:name="com\.google\.android\.apps\.healthdata" \/>/, 'Health Connect resta visibile');
});

test('the five methods the page calls exist, each for the trusted page only', () => {
  for (const method of ['voiceStart', 'voicePoll', 'voiceStop', 'speak', 'speakStop']) {
    const at = kotlin.indexOf(`fun ${method}(call: PluginCall)`);
    assert.ok(at > 0, method);
    assert.match(kotlin.slice(at - 40, at), /@PluginMethod/, `${method} si chiama dalla pagina`);
    const body = kotlin.slice(at, kotlin.indexOf('\n    }', at));
    assert.match(body, /if \(!trustedPage\(\)\) \{ call\.reject\("Origin refused", "ORIGIN"\)/, `${method} solo per la pagina fidata`);
  }
});

test('the microphone is asked by Android the first time, and never through the open permission methods of the plugin', () => {
  assert.match(kotlin, /ContextCompat\.checkSelfPermission\(context, Manifest\.permission\.RECORD_AUDIO\)/);
  assert.match(kotlin, /microphone\.launch\(Manifest\.permission\.RECORD_AUDIO\)/);
  assert.match(kotlin, /if \(granted && trustedPage\(\)\) listen\(call\) else call\.reject\("Microphone not allowed", "PERMISSION"\)/);
  assert.doesNotMatch(kotlin, /@CapacitorPlugin\([^)]*permissions/,
    'i permessi dichiarati sul plugin aprono checkPermissions e requestPermissions a ogni pagina');
});

test('the phone stops listening and speaking when the page changes, the app goes behind or closes', () => {
  const navigation = kotlin.slice(kotlin.indexOf('override fun shouldOverrideLoad'), kotlin.indexOf('@PluginMethod'));
  assert.match(navigation, /voice\?\.quiet\(\)/);
  assert.match(kotlin, /override fun handleOnPause\(\) \{[^}]*voice\?\.quiet\(\)/);
  assert.match(kotlin, /override fun handleOnDestroy\(\) \{[^}]*voice\?\.shutdown\(\)/);
});

test('the voice of the phone records nothing, writes no file and opens no connection of its own', () => {
  assert.doesNotMatch(voiceKt, /MediaRecorder|AudioRecord|java\.io\.File|FileOutputStream|HttpURLConnection|okhttp|java\.net\./);
  assert.match(voiceKt, /fun language\(asked: String\?\) = if \(asked == "it-IT"\) "it-IT" else "en-GB"/, 'la lingua da un elenco chiuso');
  assert.match(kotlin, /\.take\(Voice\.MOST_SPOKEN\)/, 'un tetto a quello che si legge in una volta');
  for (const name of ['no-speech', 'not-allowed', 'audio-capture', 'network', 'aborted']) {
    assert.ok(voiceKt.includes(`"${name}"`), `l'errore ${name} ha il nome che la pagina conosce`);
  }
});

test('the names the bridge reads are the names the phone writes', () => {
  const poll = kotlin.slice(kotlin.indexOf('fun voicePoll(call: PluginCall)'), kotlin.indexOf('fun voiceStop(call: PluginCall)'));
  for (const name of ['state', 'partial', 'final', 'error']) assert.ok(poll.includes(`.put("${name}"`), name);
  for (const state of ['listening', 'ended', 'error']) assert.ok(voiceKt.includes(`"${state}"`), state);
  assert.match(kotlin, /call\.resolve\(JSObject\(\)\.put\("done", whole\)\)/);
});

test('a listening request still waiting for the permission is closed by a stop', () => {
  const stop = kotlin.slice(kotlin.indexOf('fun voiceStop(call: PluginCall)'), kotlin.indexOf('fun speak(call: PluginCall)'));
  assert.match(stop, /listening\?\.reject\("Stopped", "ABORTED"\)\s+listening = null/);
});

test('the page itself never gets the microphone: the WebView is not given what getUserMedia needs', () => {
  assert.doesNotMatch(manifest, /MODIFY_AUDIO_SETTINGS/,
    'con RECORD_AUDIO e MODIFY_AUDIO_SETTINGS la WebView darebbe l\'audio grezzo a una pagina, senza il controllo dell\'origine');
});

test('a phone without the language says so, and a phone without a voice for it does not read with another', () => {
  assert.match(voiceKt, /ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer\.ERROR_LANGUAGE_UNAVAILABLE -> "language-not-supported"/);
  assert.match(voiceKt, /if \(engine\.setLanguage\(Locale\.forLanguageTag\(lang\)\) < TextToSpeech\.LANG_AVAILABLE\) \{\s+finish\(id, false\)/);
});
