const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const url = process.argv[2];
assert.match(url,/^http:\/\/127\.0\.0\.1:\d+$/);
(async()=>{
  const browser = await chromium.launch({channel:'chrome',headless:true});
  try {
    for (const width of [1440,375]) {
      const page = await browser.newPage({viewport:{width,height:850}});
      page.setDefaultTimeout(6500);
      const errors = [];
      page.on('pageerror', e=>errors.push(String(e)));
      const art = page.waitForResponse(r=>r.url().endsWith('/assets/campus.webp'));
      await page.goto(url);
      assert.ok((await art).ok());
      assert.equal(await page.locator('.demo-chip, [data-pass], .demo-accounts').count(),0);
      await page.locator('#portal-batch-list').getByText('验收批次',{exact:false}).first().waitFor();
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth+2));
      await page.locator('#login-username').fill('A001');
      await page.locator('#login-password').fill('Local-QA-Only-2026');
      await page.locator('#login-submit').click();
      await page.locator('#app-view:not(.hidden)').waitFor();
      if(width>500){
        await page.locator('[data-tab=adm-logs]').click();
        await page.locator('#log-search').waitFor();
        await page.locator('#btn-logout').click();
        await page.locator('#login-view:not(.hidden)').waitFor();
      }
      assert.deepEqual(errors,[]);
      await page.close();
      console.log('PASS cloud login without demo UI, viewport',width);
    }
  } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exitCode=1});
