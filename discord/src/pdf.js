// Writes a ticket as a PDF, without a library. The fonts in public/pdf are packed already
// (see art/fonts.py), and pictures are JPEG, which a PDF can hold as it is.
const PAGE = { width: 595, height: 842 };
const EDGE = 48;
const WIDTH = PAGE.width - 2 * EDGE;
const BOTTOM = 62;
const INK = '0.13 0.13 0.15';
const SOFT = '0.47 0.47 0.52';
const LINE = '0.88 0.88 0.9';
const GOLD = '0.96 0.73 0.26';
const TEAM = '0.44 0.34 0.80';
const PERSON = '0.12 0.45 0.66';
// The mark of Arete from brand/make.py, in a box of 80 by 80
const MARK = '3.52 61.77 m 28.02 8.97 l 30.58 3.46 37.12 1.06 42.63 3.62 c 48.14 6.18 50.54 12.72 47.98 18.23 c 23.48 71.03 l 20.92 76.54 14.38 78.94 8.87 76.38 c 3.36 73.82 0.96 67.28 3.52 61.77 c h 77.26 61.32 m 57.4 23.2 l 56.7 21.85 55.29 21.02 53.77 21.05 c 52.24 21.09 50.87 21.98 50.23 23.36 c 42.79 39.39 l 42.27 40.52 42.3 41.82 42.87 42.92 c 57.74 71.48 l 60.55 76.87 67.19 78.97 72.58 76.16 c 77.97 73.35 80.07 66.71 77.26 61.32 c h 33 63.4 m 33 58.98 36.58 55.4 41 55.4 c 45.42 55.4 49 58.98 49 63.4 c 49 67.82 45.42 71.4 41 71.4 c 36.58 71.4 33 67.82 33 63.4 c h';
// These only change how the sign before them looks
const isInvisible = (code) => (code >= 0xfe00 && code <= 0xfe0f) || code === 0x200d || code === 0x200b || (code >= 0x1f3fb && code <= 0x1f3ff) || code < 32;

/** False when some of this text has no letters in the fonts, such as Japanese or Arabic. */
export const canWrite = (text, fonts) => [...text].every((sign) => {
  const code = sign.codePointAt(0);
  return isInvisible(code) || code === 10 || Object.values(fonts).some((font) => font.glyphs[code] !== undefined);
});

/** The width and height in a JPEG, or null when it is not one. */
export function jpegSize(bytes) {
  if (bytes[0] !== 0xff || bytes[1] !== 0xd8) return null;
  for (let i = 2; i + 9 < bytes.length;) {
    if (bytes[i] !== 0xff) return null;
    const marker = bytes[i + 1];
    if (marker >= 0xc0 && marker <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(marker)) {
      return { height: bytes[i + 5] << 8 | bytes[i + 6], width: bytes[i + 7] << 8 | bytes[i + 8], colors: bytes[i + 9] };
    }
    i += 2 + (bytes[i + 2] << 8 | bytes[i + 3]);
  }
  return null;
}

/**
 * ticket: { title, about: [lines], messages: [{ name, team, time, text, notes: [lines], images: [JPEG bytes], follows }] }
 * fonts: fonts.json, load: gives the bytes of a .font file by name
 */
export async function makePdf(ticket, fonts, load) {
  const used = {};
  const pictures = [];
  const pages = [];
  let page;
  let y;

  const newPage = () => {
    page = { content: [], pictures: new Set() };
    pages.push(page);
    y = PAGE.height - EDGE;
  };
  const need = (height) => { if (y - height < BOTTOM) newPage(); };

  // Which font has this sign, and where
  function glyph(sign, main) {
    const code = sign.codePointAt(0);
    for (const font of [main, 'regular', 'more', 'emoji']) {
      const id = fonts[font].glyphs[code];
      if (id !== undefined) return { font, id, code, width: fonts[font].widths[id] };
    }
    const id = fonts.regular.glyphs[0xfffd] ?? 0;
    return { font: 'regular', id, code: 0xfffd, width: fonts.regular.widths[id] };
  }
  const glyphs = (text, font) => [...text].filter((sign) => !isInvisible(sign.codePointAt(0))).map((sign) => glyph(sign, font));
  const widthOf = (list, size) => list.reduce((sum, g) => sum + g.width, 0) * size / 1000;

  function draw(list, x, size, color, top = y) {
    let out = `BT ${color} rg ${x.toFixed(2)} ${top.toFixed(2)} Td`;
    for (let i = 0; i < list.length;) {
      const { font } = list[i];
      let hex = '';
      for (; i < list.length && list[i].font === font; i++) {
        hex += list[i].id.toString(16).padStart(4, '0');
        (used[font] ??= new Map()).set(list[i].id, list[i].code);
      }
      out += ` /${font} ${size} Tf <${hex}> Tj`;
    }
    page.content.push(`${out} ET`);
  }

  // Breaks text at spaces, and words that are too long anywhere
  function* wrap(text, font, size, width) {
    for (const line of text.replaceAll('\t', '    ').split(/\r?\n/)) {
      let now = [];
      let wide = 0;
      for (const word of line.split(/(?<= )/)) {
        const list = glyphs(word, font);
        const length = widthOf(list, size);
        if (wide + length > width && now.length) {
          yield now;
          now = [];
          wide = 0;
        }
        if (length <= width) {
          now.push(...list);
          wide += length;
        } else {
          for (const g of list) {
            const one = g.width * size / 1000;
            if (wide + one > width) {
              yield now;
              now = [];
              wide = 0;
            }
            now.push(g);
            wide += one;
          }
        }
      }
      yield now;
    }
  }
  function write(text, { font = 'regular', size = 10.5, height = 15, color = INK } = {}) {
    for (const list of wrap(text, font, size, WIDTH)) {
      need(height);
      y -= height;
      if (list.length) draw(list, EDGE, size, color);
    }
  }
  function picture(bytes) {
    const size = jpegSize(bytes);
    const scale = Math.min(1, 330 / size.width, 300 / size.height);
    const [width, height] = [size.width * scale, size.height * scale];
    need(height + 10);
    y -= height + 6;
    pictures.push({ bytes, ...size });
    page.pictures.add(pictures.length);
    page.content.push(`q ${width.toFixed(2)} 0 0 ${height.toFixed(2)} ${EDGE} ${y.toFixed(2)} cm /p${pictures.length} Do Q`);
    y -= 4;
  }
  const rule = () => page.content.push(`${LINE} RG 0.8 w ${EDGE} ${y.toFixed(2)} m ${PAGE.width - EDGE} ${y.toFixed(2)} l S`);

  newPage();
  page.content.push(`q ${GOLD} rg 0.4 0 0 -0.4 ${EDGE - 1} ${y + 3} cm ${MARK} f Q`);
  draw(glyphs('Arete Client', 'bold'), EDGE + 40, 15, INK, y - 18);
  y -= 46;
  write(ticket.title, { font: 'bold', size: 21, height: 27 });
  y -= 5;
  for (const line of ticket.about) write(line, { size: 9.5, height: 14, color: SOFT });
  y -= 14;
  rule();
  y -= 6;

  for (const { name, team, time, text, notes = [], images = [], follows } of ticket.messages) {
    if (!follows) {
      need(44);
      y -= 24;
      const list = glyphs(name, 'bold');
      draw(list, EDGE, 10.5, team ? TEAM : PERSON);
      draw(glyphs(`${team ? 'Team   ' : ''}${time}`, 'regular'), EDGE + widthOf(list, 10.5) + 8, 8.5, SOFT);
      y -= 1;
    }
    if (text) write(text);
    for (const bytes of images) picture(bytes);
    for (const line of notes) write(line, { size: 9.5, height: 14, color: SOFT });
  }
  if (!ticket.messages.length) {
    y -= 12;
    write('Nobody wrote anything in this ticket.', { color: SOFT });
  }
  pages.forEach((one, i) => {
    page = one;
    const list = glyphs(`${i + 1} / ${pages.length}`, 'regular');
    draw(list, PAGE.width - EDGE - widthOf(list, 8.5), 8.5, SOFT, 34);
  });

  // Everything as numbered objects, with a list of where each one starts
  const parts = [];
  const starts = [];
  const encoder = new TextEncoder();
  let length = 0;
  const add = (data) => {
    const bytes = typeof data === 'string' ? encoder.encode(data) : data;
    parts.push(bytes);
    length += bytes.length;
  };
  const object = (id, head, stream) => {
    starts[id] = length;
    if (stream === undefined) return add(`${id} 0 obj\n${head}\nendobj\n`);
    const bytes = typeof stream === 'string' ? encoder.encode(stream) : stream;
    add(`${id} 0 obj\n<<${head}/Length ${bytes.length}>>\nstream\n`);
    add(bytes);
    return add('\nendstream\nendobj\n');
  };
  let last = 2;
  const ids = (count) => Array.from({ length: count }, () => ++last);

  add('%PDF-1.7\n');
  const fontIds = {};
  for (const [name, map] of Object.entries(used)) {
    const { length: full, box, ascent, descent, widths } = fonts[name];
    const [font, child, info, file, names] = ids(5);
    fontIds[name] = font;
    const list = [...map].sort(([a], [b]) => a - b);
    const hex = (code) => [...String.fromCodePoint(code)].join('').split('').map((c) => c.charCodeAt(0).toString(16).padStart(4, '0')).join('');
    let cmap = '/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /A def /CMapType 2 def\n1 begincodespacerange <0000> <ffff> endcodespacerange\n';
    for (let i = 0; i < list.length; i += 100) {
      const some = list.slice(i, i + 100);
      cmap += `${some.length} beginbfchar\n${some.map(([id, code]) => `<${id.toString(16).padStart(4, '0')}> <${hex(code)}>`).join('\n')}\nendbfchar\n`;
    }
    object(font, `<</Type/Font/Subtype/Type0/BaseFont/Arete-${name}/Encoding/Identity-H/DescendantFonts[${child} 0 R]/ToUnicode ${names} 0 R>>`);
    object(child, `<</Type/Font/Subtype/CIDFontType2/BaseFont/Arete-${name}/CIDSystemInfo<</Registry(Adobe)/Ordering(Identity)/Supplement 0>>/CIDToGIDMap/Identity/FontDescriptor ${info} 0 R/W[${list.map(([id]) => `${id}[${widths[id]}]`).join(' ')}]>>`);
    object(info, `<</Type/FontDescriptor/FontName/Arete-${name}/Flags 4/FontBBox[${box.join(' ')}]/ItalicAngle 0/Ascent ${ascent}/Descent ${descent}/CapHeight 700/StemV 80/FontFile2 ${file} 0 R>>`);
    object(file, `/Filter/FlateDecode/Length1 ${full}`, await load(name));
    object(names, '', `${cmap}endcmap CMapName currentdict /CMap defineresource pop end end`);
  }
  const pictureIds = pictures.map(({ bytes, width, height, colors }) => {
    const [id] = ids(1);
    const space = { 1: 'DeviceGray', 3: 'DeviceRGB', 4: 'DeviceCMYK' }[colors];
    object(id, `/Type/XObject/Subtype/Image/Width ${width}/Height ${height}/ColorSpace/${space}/BitsPerComponent 8/Filter/DCTDecode`, bytes);
    return id;
  });
  const fontList = Object.entries(fontIds).map(([name, id]) => `/${name} ${id} 0 R`).join('');
  const pageIds = pages.map((one) => {
    const [id, content] = ids(2);
    const images = [...one.pictures].map((n) => `/p${n} ${pictureIds[n - 1]} 0 R`).join('');
    object(id, `<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${PAGE.width} ${PAGE.height}]/Contents ${content} 0 R/Resources<</Font<<${fontList}>>/XObject<<${images}>>>>>>`);
    object(content, '', one.content.join('\n'));
    return id;
  });
  object(1, '<</Type/Catalog/Pages 2 0 R>>');
  object(2, `<</Type/Pages/Count ${pageIds.length}/Kids[${pageIds.map((id) => `${id} 0 R`).join(' ')}]>>`);
  const table = length;
  add(`xref\n0 ${last + 1}\n0000000000 65535 f \n${Array.from({ length: last }, (_, i) => `${String(starts[i + 1]).padStart(10, '0')} 00000 n \n`).join('')}`);
  add(`trailer\n<</Size ${last + 1}/Root 1 0 R>>\nstartxref\n${table}\n%%EOF\n`);

  const file = new Uint8Array(length);
  let at = 0;
  for (const part of parts) {
    file.set(part, at);
    at += part.length;
  }
  return file;
}
