import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { fileURLToPath, pathToFileURL } from 'node:url';

// Usage: node tools/hud-event-browser-regression.mjs <Edge or Chrome executable> [events.html]
const [browser, source = fileURLToPath(new URL('../src/main/resources/assets/rhythmc_maker/textures/gui/events.html', import.meta.url))] = process.argv.slice(2);
if (!browser) throw new Error('Provide a Chromium browser executable');
const scratch = new URL('../.ai_generated_util_file/', import.meta.url);
mkdirSync(scratch, { recursive: true });
const fixture = new URL('hud-event-regression.html', scratch);
const profile = fileURLToPath(new URL('hud-event-browser-profile/', scratch));
function checkCards() {
  const require = (condition, message) => { if (!condition) throw new Error(message); };
  try {
    const progress = { id: 1, title: '加载谱面', detail: '正在解码歌曲并预载目标区块', progress: 1, exiting: false };
    const toast = id => ({ id, title: '删除长按音符', detail: '已删除 12 个长按音符段', progress: -1, exiting: false });
    const stack = document.querySelector('#stack');
    window.rhythmcEvents([progress]);
    const original = stack.firstElementChild;
    const animation = original.getAnimations().find(animation => animation.animationName === 'enter');
    require(animation, 'missing initial entry animation');
    const observer = new MutationObserver(() => {});
    observer.observe(stack, { childList: true });
    for (let percent = 2; percent < 100; percent++) {
      window.rhythmcEvents([{ ...progress, progress: percent }]);
      require(stack.firstElementChild === original, 'progress card identity changed');
      require(observer.takeRecords().length === 0, 'progress update reattached the card at ' + percent + '%');
      require(original.getAnimations().includes(animation), 'progress update restarted the CSS animation');
      require(original.querySelector('.percent').textContent === percent + '%', 'progress label did not update');
    }
    const older = Array.from({ length: 7 }, (_, index) => toast(8 - index));
    window.rhythmcEvents([...older, { ...progress, progress: 100 }]);
    require(stack.lastElementChild === original && original.classList.contains('shift'), 'new toasts must push the original card down');
    for (const activeAnimation of stack.getAnimations({ subtree: true })) activeAnimation.finish();
    for (const width of [180, 240, 360]) {
      document.body.style.width = width + 'px';
      const cards = [...stack.children];
      require(cards.length === 8, 'expected eight visible cards');
      for (const card of cards) {
        const rect = card.getBoundingClientRect();
        require(rect.left >= 0 && rect.right <= width && rect.top >= 0 && rect.bottom <= 8 * 74 + 4,
          'card is clipped in the fixed viewport at width ' + width);
      }
    }
    window.rhythmcEvents([...older, { ...progress, progress: 100, exiting: true }]);
    require(original.getAnimations().some(animation => animation.animationName === 'leave'), '100% card must leave');
    window.rhythmcEvents([toast(9), ...older]);
    require(!original.isConnected && stack.firstElementChild.dataset.id === '9', 'success must use a separate card');
    document.documentElement.dataset.regression = 'passed';
  } catch (error) {
    document.documentElement.dataset.regression = error.message;
  }
}
writeFileSync(fixture, `${readFileSync(source, 'utf8')}\n<script>(${checkCards})();</script>`);
const result = spawnSync(browser, ['--headless', '--disable-gpu', '--no-first-run', `--user-data-dir=${profile}`,
  '--window-size=800,700', '--dump-dom', pathToFileURL(fileURLToPath(fixture)).href], { encoding: 'utf8', timeout: 25_000 });
const status = result.stdout?.match(/<html[^>]+data-regression="([^"]+)"/)?.[1];
if (result.status !== 0 || status !== 'passed') throw new Error(status ?? `Chromium did not return a result: ${result.error ?? result.status}`);
console.log('HUD browser regression passed (98 progress updates, eight cards at three widths, exit and success).');
