// Small touches on every page. Each screen still works without them.
(() => {
  // "Saved" messages float up and go, so they are seen wherever the page is scrolled
  const notes = document.querySelectorAll('main > p.success');
  if (notes.length) {
    const tray = document.createElement('div');
    tray.className = 'toasts no-print';
    tray.setAttribute('role', 'status');
    notes.forEach(note => {
      note.classList.add('toast');
      tray.appendChild(note);
      setTimeout(() => note.classList.add('gone'), 4500);
      note.addEventListener('click', () => note.remove());
    });
    document.body.appendChild(tray);
  }

  // a thin bar while the next page is on its way
  document.addEventListener('submit', event => setTimeout(() => {
    const form = event.target;
    if (!event.defaultPrevented && form.method !== 'dialog' && !form.action.includes('download')
        && !(event.submitter && (event.submitter.formAction || '').includes('download'))) {
      document.body.classList.add('busy');
    }
  }));
  window.addEventListener('pageshow', () => document.body.classList.remove('busy'));

  // the menu button: shrink or widen the side menu, or open it on a small screen
  const root = document.documentElement;
  const menu = document.querySelector('.topbar');
  document.querySelector('.side-toggle')?.addEventListener('click', () => {
    if (window.matchMedia('(max-width: 1024px)').matches) {
      menu.classList.toggle('open');
      return;
    }
    const mini = root.classList.toggle('side-mini');
    try { localStorage.setItem(root.dataset.menuKey, mini ? 'mini' : 'full'); } catch (e) { }
    window.dispatchEvent(new Event('resize'));
  });
  // with icons only, names show on hovering
  document.querySelectorAll('.nav a, .account a').forEach(link => link.title = link.textContent.trim());
  document.querySelectorAll('.sections a').forEach(link => {
    link.dataset.short = link.textContent.trim().charAt(0);
    link.title = link.textContent.trim();
  });

  // the current screen is in view when the menu has to scroll
  document.querySelector('.nav a.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
})();

// tables marked data-tools get a search box, and sort by any heading
document.querySelectorAll('table[data-tools]').forEach(table => {
  const body = table.tBodies[0];
  const rows = [...body.querySelectorAll('tr[data-row]')];
  if (rows.length === 0) return;
  const tools = document.createElement('div');
  tools.className = 'table-tools no-print';
  tools.innerHTML = '<input type="search" placeholder="Search…" aria-label="Search the table">';
  table.parentElement.before(tools);
  tools.firstChild.addEventListener('input', event => {
    const word = event.target.value.trim().toLowerCase();
    rows.forEach(row => row.hidden = !row.cells[0].textContent.toLowerCase().includes(word));
    // the totals are of every row, so they are not shown beside a few
    if (table.tFoot) table.tFoot.hidden = word !== '';
  });
  // a button's text, or the cell's, without the hidden list behind it; dates as dd-MM-yyyy sort by year
  const value = (row, i) => (row.cells[i].querySelector('button') || row.cells[i]).textContent
      .replace(/[₹,%]/g, '').trim().replace(/^(\d\d)-(\d\d)-(\d{4})$/, '$3$2$1');
  const headings = [...table.tHead.rows[0].cells];
  headings.forEach((heading, i) => {
    if (!heading.textContent.trim()) return;
    heading.classList.add('sort');
    heading.tabIndex = 0;
    const sort = () => {
      const up = heading.getAttribute('aria-sort') !== 'ascending';
      headings.forEach(other => other.removeAttribute('aria-sort'));
      heading.setAttribute('aria-sort', up ? 'ascending' : 'descending');
      rows.sort((a, b) => (up ? 1 : -1) * value(a, i).localeCompare(value(b, i), undefined, {numeric: true}));
      rows.forEach(row => body.appendChild(row));
    };
    heading.addEventListener('click', sort);
    heading.addEventListener('keydown', event => { if (event.key === 'Enter') sort(); });
  });
});
