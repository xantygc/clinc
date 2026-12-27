// Genera los gráficos de la ficha de Play Store a partir de icon.svg.
// Uso: node store/make-assets.js   (requiere Playwright con Chromium)
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const dir = path.join(__dirname, 'assets');
const icon = fs.readFileSync(path.join(dir, 'icon.svg'), 'utf8');
const name = process.env.APP_NAME || 'Clinc!';
const b64 = Buffer.from(icon).toString('base64');

async function shot(browser, w, h, html, file) {
  const page = await browser.newPage({ viewport: { width: w, height: h } });
  await page.setContent(html);
  await page.screenshot({ path: path.join(dir, file) });
  await page.close();
}

(async () => {
  const browser = await chromium.launch();
  // Icono de la tienda: 512x512 PNG, sin transparencia ni esquinas redondeadas (Play las aplica).
  await shot(browser, 512, 512,
    `<body style="margin:0"><img src="data:image/svg+xml;base64,${b64}" width="512" height="512"></body>`,
    'play-icon-512.png');
  // Gráfico de funciones: 1024x500.
  await shot(browser, 1024, 500,
    `<body style="margin:0;width:1024px;height:500px;background:#00695C;display:flex;align-items:center;justify-content:center;gap:48px;font-family:sans-serif;color:#fff">
       <img src="data:image/svg+xml;base64,${b64}" width="260" height="260" style="border-radius:56px">
       <div><div style="font-size:112px;font-weight:700">${name}</div>
       <div style="font-size:40px;opacity:.9">Cuentas claras, en pareja</div></div></body>`,
    'feature-graphic-1024x500.png');
  await browser.close();
})();
