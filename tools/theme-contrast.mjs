#!/usr/bin/env node
// 五版主题对比度校验（WCAG 2.x）。正文>=4.5，标题>=3。
const pairs = {
  "白 Light":      { text: ["#191C20","#F8F9FC"], sub: ["#44474F","#F8F9FC"], brand: ["#FFFFFF","#1F4FD8"] },
  "黑 Dark":       { text: ["#E2E2E6","#0E1014"], sub: ["#C4C6D0","#0E1014"], brand: ["#002D7A","#B4C5FF"] },
  "高对比 HighContrast": { text: ["#000000","#FFFFFF"], sub: ["#1A1A1A","#FFFFFF"], brand: ["#FFFFFF","#0033CC"] },
  "品牌 Brand":    { text: ["#0F1730","#EEF2FF"], sub: ["#33406B","#EEF2FF"], brand: ["#FFFFFF","#1F4FD8"] },
  "纸质 Paper":    { text: ["#2B2417","#F5EFE6"], sub: ["#4A3F30","#F5EFE6"], brand: ["#FFFFFF","#8A5A2B"] },
};
const lin = c => { c/=255; return c<=0.03928 ? c/12.92 : ((c+0.055)/1.055)**2.4; };
const L = h => { h=h.replace('#',''); const r=parseInt(h.slice(0,2),16),g=parseInt(h.slice(2,4),16),b=parseInt(h.slice(4,6),16); return 0.2126*lin(r)+0.7152*lin(g)+0.0722*lin(b); };
const ratio = (a,b) => { const la=L(a),lb=L(b),hi=Math.max(la,lb),lo=Math.min(la,lb); return (hi+0.05)/(lo+0.05); };
let fail = 0;
for (const [name,p] of Object.entries(pairs)) {
  const t = ratio(...p.text), s = ratio(...p.sub), br = ratio(...p.brand);
  const ok = t>=4.5 && s>=4.5 && br>=3;
  if(!ok) fail++;
  console.log(`${name}: 正文text=${t.toFixed(2)} 正文sub=${s.toFixed(2)} 标题onBrand=${br.toFixed(2)} -> ${ok?'PASS':'FAIL'}`);
}
if (fail) { console.error(`FAIL: ${fail} 版未达标`); process.exit(1); }
console.log('ALL PASS (正文>=4.5, 标题>=3)');
