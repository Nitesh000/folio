const { chromium } = require('playwright');
const pages = require(process.argv[2]);
(async () => {
  const b = await chromium.launch();
  for (const p of pages) {
    const pg = await b.newPage({ viewport: { width: p.w, height: p.h }, deviceScaleFactor: 1 });
    await pg.goto('file://' + p.html); await pg.evaluate(() => document.fonts.ready);
    await pg.waitForTimeout(150);
    await pg.screenshot({ path: p.png }); await pg.close();
  }
  await b.close();
})();
