// Makes the website's privacy page from PRIVACY.md, so the two never differ: node scripts/privacy.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath, pathToFileURL } from 'node:url';

export const SOURCE = fileURLToPath(new URL('../../PRIVACY.md', import.meta.url));
export const PAGE = fileURLToPath(new URL('../../web/public/privacy.html', import.meta.url));

const escape = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

const styled = (text) =>
  escape(text)
    .replace(/\[([^\]]+)\]\((https:[^)\s]+)\)/g, '<a href="$2">$1</a>')
    .replace(/(^|[\s(])(https:\/\/[^\s)]*[^\s).,])/g, '$1<a href="$2">$2</a>')
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\*([^*]+)\*/g, '<em>$1</em>')
    .replace(/^_(.+)_$/, '<em>$1</em>');

/** Every second part stands between backticks and stays as it is. */
const inline = (text) =>
  text.split('`').map((part, i) => (i % 2 ? `<code>${escape(part)}</code>` : styled(part))).join('');

/** The few parts of Markdown that PRIVACY.md uses: headings, paragraphs and lists (nested by two spaces). */
export function privacyPage(markdown) {
  const blocks = [];
  for (const line of markdown.split('\n')) {
    const heading = line.match(/^(#+) (.*)$/);
    const item = line.match(/^( *)- (.*)$/);
    if (!line.trim()) blocks.push(null);
    else if (heading) blocks.push({ tag: `h${heading[1].length}`, text: heading[2] }, null);
    else if (item) blocks.push({ tag: 'li', level: item[1].length / 2 + 1, text: item[2] });
    else if (blocks.at(-1)) blocks.at(-1).text += ` ${line.trim()}`;
    else blocks.push({ tag: 'p', text: line.trim() });
  }
  let html = '';
  let depth = 0;
  const closeTo = (level) => {
    for (; depth > level; depth -= 1) html += '</li>\n</ul>\n';
  };
  for (const block of blocks.filter(Boolean)) {
    const level = block.level || 0;
    closeTo(level);
    if (!level) html += `<${block.tag}>${inline(block.text)}</${block.tag}>\n`;
    else {
      html += depth === level ? '</li>\n' : '\n<ul>\n';
      depth = level;
      html += `<li>${inline(block.text)}`;
    }
  }
  closeTo(0);
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Planner – Privacy policy</title>
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<style>
body{font-family:system-ui,sans-serif;margin:0;background:#f6f7fb;color:#1b1b1f}
main{max-width:44rem;margin:0 auto;padding:2rem 1.25rem 4rem;line-height:1.55;overflow-wrap:break-word}
h1{font-size:1.75rem}h2{font-size:1.2rem;margin-top:2rem}li{margin:.5rem 0}
a{color:#2b5bb5}
@media (prefers-color-scheme:dark){body{background:#121318;color:#e3e2e9}a{color:#b0c6ff}}
</style>
</head>
<body>
<!-- Made from PRIVACY.md by windows/scripts/privacy.mjs: change it there. -->
<main>
${html}</main>
</body>
</html>
`;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  writeFileSync(PAGE, privacyPage(readFileSync(SOURCE, 'utf8')));
}
