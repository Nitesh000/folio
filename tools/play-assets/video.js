const { chromium } = require('playwright');
const { spawn } = require('child_process');
(async () => {
  const [html, outFile, fps] = [process.argv[2], process.argv[3], 30];
  const b = await chromium.launch();
  const pg = await b.newPage({ viewport: { width: 1920, height: 1080 } });
  await pg.goto('file://' + html); await pg.evaluate(() => document.fonts.ready);
  await pg.waitForTimeout(500);
  const total = await pg.evaluate(() => window.TOTAL);
  const ff = spawn('ffmpeg', ['-v','error','-y','-f','image2pipe','-framerate',String(fps),'-c:v','mjpeg','-i','-',
    '-f','lavfi','-i','anullsrc=r=48000:cl=stereo','-shortest',
    '-c:v','libx264','-preset','slow','-crf','18','-pix_fmt','yuv420p','-movflags','+faststart','-c:a','aac','-b:a','128k', outFile], { stdio: ['pipe','inherit','inherit'] });
  const n = Math.round(total * fps);
  for (let i = 0; i < n; i++) {
    await pg.evaluate((t) => window.render(t), i / fps);
    const buf = await pg.screenshot({ type: 'jpeg', quality: 92 });
    if (!ff.stdin.write(buf)) await new Promise(r => ff.stdin.once('drain', r));
  }
  ff.stdin.end(); await new Promise(r => ff.on('close', r)); await b.close();
  console.log('frames', n, 'seconds', total);
})();
