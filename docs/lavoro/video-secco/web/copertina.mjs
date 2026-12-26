// copertina.mjs uscita.png t scala : la scena del gancio senza scritte, con il titolo della copertina
import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs'; import fs from 'fs'; import {servi,OPZ} from './servi.mjs';
const [out,t,sc]=[process.argv[2],+process.argv[3],+process.argv[4]]; const s=await servi('.'), b=await chromium.launch(OPZ), p=await b.newPage(); p.on('pageerror',e=>console.log('ERRORE',e.message));
await p.goto(`http://127.0.0.1:${s.address().port}/film.html?sc=${sc}`); await p.waitForFunction(()=>window.pronto,null,{timeout:60000});
const d=await p.evaluate(async({t,sc})=>{ await document.fonts.load('900 40px Jost'); F.disegna(t); const x=I.c.getContext('2d'); x.globalAlpha=1; x.filter='none'; x.globalCompositeOperation='source-over'; F.scene()[0][2](t);
  const GIU=228, o=document.createElement('canvas'); o.width=I.c.width; o.height=I.c.height; o.getContext('2d').drawImage(I.c,0,0);
  x.save(); x.setTransform(sc,0,0,sc,0,0); x.fillStyle='#120310'; x.fillRect(0,0,1080,1920); x.drawImage(o,0,GIU,1080,1920); x.lineJoin='round'; x.textAlign='center'; x.textBaseline='middle';
  const g=x.createLinearGradient(0,0,0,820); g.addColorStop(0,'rgba(10,3,16,1)'); g.addColorStop(.26,'rgba(10,3,16,.96)'); g.addColorStop(.62,'rgba(10,3,16,.42)'); g.addColorStop(1,'rgba(10,3,16,0)'); x.fillStyle=g; x.fillRect(0,0,1080,820);
  const T=(s,X,y,c,col,o)=>{ x.font=`900 ${c}px Jost`; x.lineWidth=c*o; x.strokeStyle='#0a0518'; x.strokeText(s,X,y); x.fillStyle=col; x.fillText(s,X,y); };
  T('TI ALLENI DA ANNI',540,346,82,'#fff',.26); T('MA RESTI',540,438,82,'#fff',.26); T('SECCO?',540,590,208,'#ff4d6d',.19);
  const Y=1520,H=138; x.font='900 74px Jost'; const L=x.measureText('ECCO I 3 ERRORI').width+120; x.beginPath(); x.roundRect(540-L/2,Y-H/2,L,H,H/2); x.fillStyle='#ffc64b'; x.fill(); x.lineWidth=10; x.strokeStyle='#0a0518'; x.stroke(); x.fillStyle='#14081f'; x.fillText('ECCO I 3 ERRORI',540,Y+4); x.restore(); return I.c.toDataURL('image/png'); },{t,sc});
fs.writeFileSync(out,Buffer.from(d.split(',')[1],'base64')); await b.close(); s.close();
