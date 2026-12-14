// Renders screens.html (#1..#6) to 1080x1920 PNGs in ../
// Fonts: put roboto-latin-{400,500,600,700}-normal.woff2 and material-icons-latin-400-normal.woff2
// (from npm @fontsource/roboto and @fontsource/material-icons) next to screens.html first.
const { chromium } = require('playwright');
const path = require('path');
const names = ['dashboard', 'spending', 'budgets', 'cash-payment', 'summary', 'settings'];
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 540, height: 960 }, deviceScaleFactor: 2 });
  const url = 'file://' + path.join(__dirname, 'screens.html');
  for (let i = 1; i <= 6; i++) {
    await p.goto(url + '#' + i);
    await p.reload();
    await p.evaluate(() => document.fonts.ready);
    await p.screenshot({ path: path.join(__dirname, '..', `0${i}-${names[i - 1]}.png`) });
  }
  await b.close();
})();
