// ===================== MoMo auto-entry (Spending Tracker phone app) =====================
// Adds each "You have received" M-Money payment from the Guild SIM to the Contributions table,
// the same way it's filled in by hand:
//  - next row after the last record, with a blank row first when a new month starts
//    (that blank row is what restarts the C/Mo count in "Send Emails")
//  - date as a date cell, the name from the SMS, and the student's Email: from their earlier rows,
//    or else looked up in the CMU Google directory (the same one Gmail's "To" suggestions use)
//  - the amount split into 5,000 chunks over the student's next unpaid months this semester
//  - money beyond what one student can still pay this semester goes into extra rows named
//    "⚠ OTHER STUDENT – paid by ..." for you to rename
//  - partial amounts (not a multiple of 5,000) and placeholder rows are highlighted for review
//  - money whose SMS never arrived (the balance jumped more than the payment) goes into
//    "⚠ UNKNOWN – missing MoMo SMS" rows just before the payment that revealed it; if that SMS turns
//    up late, it fills the unknown row instead of being counted twice
// Columns #, INV NO and Tot_Amount are left alone (they're pre-filled / formulas).
// Every payment is logged in the hidden "_MoMoSync" tab, so nothing is ever added twice.
// Every 5 minutes, receipts of new MoMo rows are made and emailed with the Treasury code
// (makeReceipt and sendReceiptEmail in Code.gs) - see momoAutoReceipts below.
//
// SET-UP: add this as a NEW script file next to the Treasury code - don't replace that code.
//  1. Extensions -> Apps Script -> "+" next to Files -> Script -> name it MomoSync -> paste this -> Save.
//  2. Deploy -> New deployment -> type "Web app". Execute as: Me. Who has access: Anyone. Deploy.
//  3. Allow access when Google asks, then copy the Web app URL (ends in /exec) into the PC app.
//  4. Email look-up: Services "+" -> People API -> Add. Then pick momoTestDirectory in the function
//     list at the top and click Run once, so Google asks for permission to read the directory.
//  5. Automatic receipts: pick momoStartAutoReceipts in the function list and click Run once.
//     It starts a 5-minute timer (see Triggers, the alarm-clock icon). momoStopAutoReceipts stops it.
// After editing this file later: Deploy -> Manage deployments -> edit -> Version: New version.

const MOMO = {
  TOKEN: '__TOKEN__',
  SHEET: 'Contributions',
  SEMESTER_START: '2026-08-01', // first day of the current semester (yyyy-mm-dd) - update each semester
  CHUNK: 5000,                  // one month
  MONTHS: 4,                    // months per semester
  LOG_SHEET: '_MoMoSync',
  REVIEW_COLOR: '#FCE8B2',
  COL: { NUM: 1, DATE: 3, NAME: 4, MONTH1: 5, SENT: 10, EMAIL: 12, LINK: 13 },
  EMAIL_DOMAIN: 'andrew.cmu.edu',
  UNKNOWN: '⚠ UNKNOWN – missing MoMo SMS',
};

const MOMO_NOTE = 'Added from MoMo SMS';
const MOMO_GAP_LINE = 'Missing between: ';

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return momoReply_({ ok: false, error: 'Bad request' });
  }
  if (body.token !== MOMO.TOKEN) {
    return momoReply_({ ok: false, error: 'Wrong token - copy the script from the PC app again and redeploy' });
  }
  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    const result = momoAddPayments_(body.rows || []);
    return momoReply_(Object.assign({ ok: true }, result));
  } catch (err) {
    return momoReply_({ ok: false, error: String((err && err.message) || err) });
  } finally {
    lock.releaseLock();
  }
}

/** Lets the PC app check the deployment. */
function doGet() {
  return momoReply_({ ok: true, app: 'SpendingTracker sheet sync' });
}

/** Treasury menu: fills the empty Emails of the selected rows from the CMU directory. */
function momoFindEmailsForSelection() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = ss.getActiveSheet();
  const range = sheet.getActiveRange();
  let found = 0, unsure = 0, none = 0;
  for (let row = range.getRow(); row < range.getRow() + range.getNumRows(); row++) {
    if (row === 1) continue;
    const name = String(sheet.getRange(row, MOMO.COL.NAME).getValue()).trim();
    const emailCell = sheet.getRange(row, MOMO.COL.EMAIL);
    if (!name || name.startsWith('⚠') || String(emailCell.getValue()).trim()) continue;
    const r = momoDirectoryLookup_(name);
    if (r.error) {
      SpreadsheetApp.getUi().alert('Email look-up failed: ' + r.error);
      return;
    }
    if (r.email) {
      emailCell.setValue(r.email);
      found++;
    } else if (r.candidates.length) {
      emailCell.setNote('Several people match "' + name + '":\n' + r.candidates.join('\n'));
      unsure++;
    } else {
      none++;
    }
    ss.toast('Looking up emails... ' + (found + unsure + none) + ' done', 'Treasury', 3);
  }
  ss.toast('✅ ' + found + ' found, ' + unsure + ' with several matches (see the cell notes), ' + none + ' not found.', 'Treasury', 8);
}

/** Run once from the editor after adding the People API service, to grant directory access. */
function momoTestDirectory() {
  const r = momoDirectoryLookup_('Mwesigye Emmy');
  Logger.log(r.error ? 'Error: ' + r.error : 'Found: ' + (r.email || 'none') + (r.candidates.length ? ' / candidates: ' + r.candidates : ''));
}

/**
 * Makes and emails the receipts of rows added from MoMo, like "Generate Receipt" then "Send Emails"
 * from the Treasury menu. Runs every 5 minutes once momoStartAutoReceipts has been run; can also be run by hand.
 * A row is left alone (and done on a later run) while it has no email, is still an "⚠ OTHER STUDENT"
 * row, or its name is still orange for review - clear the orange once you've checked it.
 * Each receipt sent, or failure, is written to the _MoMoSync log.
 */
function momoAutoReceipts() {
  const lock = LockService.getDocumentLock();
  if (!lock.tryLock(10000)) return; // the previous run is still busy; the next one carries on
  try {
    const started = Date.now();
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const sheet = ss.getSheetByName(MOMO.SHEET);
    const log = momoLogSheet_(ss);
    const n = sheet.getLastRow() - 1;
    if (n < 1) return;
    const values = sheet.getRange(2, 1, n, MOMO.COL.LINK).getValues();
    const nameCells = sheet.getRange(2, MOMO.COL.NAME, n, 1);
    const notes = nameCells.getNotes();
    const colors = nameCells.getBackgrounds();
    for (let i = 0; i < n; i++) {
      if (Date.now() - started > 4 * 60 * 1000) break; // stay inside Google's 6-minute limit; the next run carries on
      const r = values[i];
      const name = String(r[MOMO.COL.NAME - 1]).trim();
      if (String(notes[i][0]).indexOf(MOMO_NOTE) !== 0 || !name || name.startsWith('⚠')) continue;
      if (String(colors[i][0]).toLowerCase() === MOMO.REVIEW_COLOR.toLowerCase()) continue;
      const email = String(r[MOMO.COL.EMAIL - 1]).trim();
      if (!email || String(r[MOMO.COL.SENT - 1]).trim()) continue;
      const row = i + 2;
      const p = { name: name, amount: r[8] };
      try {
        if (!String(r[MOMO.COL.LINK - 1]).trim()) makeReceipt(sheet, row);
        if (sendReceiptEmail(sheet, row)) momoLog_(log, p, 'Receipt emailed to ' + email, String(row));
      } catch (err) {
        momoLog_(log, p, 'Receipt failed: ' + String((err && err.message) || err), String(row));
      }
    }
  } finally {
    lock.releaseLock();
  }
}

/** Run once from the editor: makes and emails MoMo receipts every 5 minutes from now on. */
function momoStartAutoReceipts() {
  momoStopAutoReceipts();
  ScriptApp.newTrigger('momoAutoReceipts').timeBased().everyMinutes(5).create();
  momoAutoReceipts();
  Logger.log('Automatic receipts are on: every 5 minutes.');
}

/** Run from the editor to stop the automatic receipts. */
function momoStopAutoReceipts() {
  ScriptApp.getProjectTriggers()
    .filter(t => t.getHandlerFunction() === 'momoAutoReceipts')
    .forEach(t => ScriptApp.deleteTrigger(t));
}

/** Optional Treasury menu item: shows the log of payments added from the phone. */
function momoShowLog() {
  const log = momoLogSheet_(SpreadsheetApp.getActiveSpreadsheet());
  log.showSheet();
  log.activate();
}

function momoAddPayments_(payments) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = ss.getSheetByName(MOMO.SHEET);
  if (!sheet) throw new Error('No tab named "' + MOMO.SHEET + '"');
  const tz = ss.getSpreadsheetTimeZone();
  const log = momoLogSheet_(ss);
  const seen = momoLoggedKeys_(log);
  const semesterStart = Utilities.parseDate(MOMO.SEMESTER_START + ' 00:00:00', tz, 'yyyy-MM-dd HH:mm:ss');

  // The table, read once; data[i] is sheet row i + 2 and is kept up to date as rows are added.
  const width = MOMO.COL.LINK;
  const lastRow = sheet.getLastRow();
  const data = lastRow > 1 ? sheet.getRange(2, 1, lastRow - 1, width).getValues() : [];
  // The name cells' notes: rows this script added carry its note; only the others count as typed in by hand.
  const notes = lastRow > 1 ? sheet.getRange(2, MOMO.COL.NAME, lastRow - 1, 1).getNotes().map(r => r[0]) : [];
  const byScript = (i) => String(notes[i] || '').indexOf(MOMO_NOTE) === 0;

  let added = 0;
  let skipped = 0;
  payments.forEach(p => {
    const key = String(p.key || '');
    if (!key || seen.has(key)) { skipped++; return; }
    const day = momoParseDay_(p.date, tz);
    const name = String(p.name || '').replace(/\s+/g, ' ').trim();
    const amount = Math.round(Number(p.amount) || 0);
    if (!day || !name || amount <= 0) {
      momoLog_(log, p, 'Skipped: incomplete payment', '');
      seen.add(key); skipped++;
      return;
    }
    // Already typed in by hand (same student, same day)? The PC app also holds back payments marked as copied.
    const existing = data.findIndex((r, i) => !byScript(i) &&
      momoSameDay_(r[MOMO.COL.DATE - 1], day, tz) && momoSameName_(r[MOMO.COL.NAME - 1], name));
    if (existing >= 0) {
      momoLog_(log, p, 'Already in sheet', String(existing + 2));
      seen.add(key); skipped++;
      return;
    }

    // The balance jumped by more than the previous SMS + this payment: money came in whose SMS never arrived.
    const gap = Math.round(Number(p.gap) || 0);
    if (gap > 0 && p.prevDate) {
      const gapRows = momoGapEntries_(gap).map(entry => {
        const row = momoNextRow_(sheet, data, day, tz);
        momoPutRow_(sheet, data, notes, row, day, entry, '', momoGapNote_(p, gap));
        return row;
      });
      momoLog_(log, { key: 'GAP:' + key, date: p.date, name: MOMO.UNKNOWN, amount: gap },
        'Unknown: money without an SMS, found from the balance of ' + name + "'s SMS", gapRows.join(', '));
      seen.add('GAP:' + key);
    }

    const entries = momoSplit_(data, name, amount, semesterStart);
    let email = momoFindEmail_(data, name);
    let lookup = null;
    if (!email && entries.some(en => !en.placeholder)) {
      lookup = momoDirectoryLookup_(name);
      email = lookup.email;
    }

    // A late SMS: fill the unknown row made for it earlier instead of counting the money twice
    const unknown = momoUnknownRowsFor_(data, notes, String(p.date || ''));
    const match = unknown.find(i => momoRowTotal_(data[i]) === amount);
    if (match !== undefined && entries.length === 1 && !entries[0].placeholder) {
      const row = match + 2;
      momoPutRow_(sheet, data, notes, row, day, entries[0], email,
        momoNote_(p, entries[0], lookup) + '\n\nArrived late: fills the unknown row made when its SMS was missing.');
      momoLog_(log, p, 'Added (filled the unknown row)', String(row));
      seen.add(key);
      added++;
      return;
    }

    const rows = entries.map(entry => {
      const row = momoNextRow_(sheet, data, day, tz);
      let note = momoNote_(p, entry, entry.placeholder ? null : lookup);
      if (unknown.length && !entry.placeholder) {
        note += '\n\nArrived late, while row ' + unknown.map(i => i + 2).join(', ') +
          ' holds unknown money from that time - check whether it is this payment.';
        entry.review = true;
      }
      momoPutRow_(sheet, data, notes, row, day, entry, entry.placeholder ? '' : email, note);
      return row;
    });
    momoLog_(log, p, 'Added', rows.join(', '));
    seen.add(key);
    added++;
  });
  return { added: added, skipped: skipped, received: payments.length };
}

/**
 * Splits a payment into rows: the sender's next unpaid months this semester first,
 * then 20,000 (4 x 5,000) per extra row for other students.
 */
function momoSplit_(data, name, amount, semesterStart) {
  const paid = new Array(MOMO.MONTHS).fill(false);
  data.forEach(r => {
    const d = r[MOMO.COL.DATE - 1];
    if (!(d instanceof Date) || d < semesterStart || !momoSameName_(r[MOMO.COL.NAME - 1], name)) return;
    for (let m = 0; m < MOMO.MONTHS; m++) {
      if (Number(r[MOMO.COL.MONTH1 - 1 + m]) > 0) paid[m] = true;
    }
  });

  const entries = [];
  let left = amount;
  const own = { name: name, months: new Array(MOMO.MONTHS).fill(0), placeholder: false, review: false };
  for (let m = 0; m < MOMO.MONTHS && left > 0; m++) {
    if (paid[m]) continue;
    const v = Math.min(MOMO.CHUNK, left);
    own.months[m] = v;
    left -= v;
    if (v < MOMO.CHUNK) own.review = true;
  }
  if (own.months.some(v => v)) entries.push(own);
  while (left > 0) {
    const other = { name: '⚠ OTHER STUDENT – paid by ' + name, months: new Array(MOMO.MONTHS).fill(0), placeholder: true, review: true };
    for (let m = 0; m < MOMO.MONTHS && left > 0; m++) {
      const v = Math.min(MOMO.CHUNK, left);
      other.months[m] = v;
      left -= v;
    }
    entries.push(other);
  }
  return entries;
}

/** Writes one entry into [row]: date, name, months, email (if any), the note and the review colour. */
function momoPutRow_(sheet, data, notes, row, day, entry, email, note) {
  const i = row - 2;
  sheet.getRange(row, MOMO.COL.DATE, 1, 2 + MOMO.MONTHS)
    .setValues([[day, entry.name].concat(entry.months.map(v => v || ''))]);
  data[i][MOMO.COL.DATE - 1] = day;
  data[i][MOMO.COL.NAME - 1] = entry.name;
  entry.months.forEach((v, m) => { data[i][MOMO.COL.MONTH1 - 1 + m] = v || ''; });
  sheet.getRange(row, MOMO.COL.EMAIL).setValue(email || '');
  data[i][MOMO.COL.EMAIL - 1] = email || '';
  const nameCell = sheet.getRange(row, MOMO.COL.NAME);
  nameCell.setNote(note);
  notes[i] = note;
  nameCell.setBackground(entry.review ? MOMO.REVIEW_COLOR : null);
}

/** A gap is split like an overpayment: rows of up to 20,000 (4 x 5,000), the rest in a last row. */
function momoGapEntries_(gap) {
  const entries = [];
  let left = gap;
  while (left > 0) {
    const entry = { name: MOMO.UNKNOWN, months: new Array(MOMO.MONTHS).fill(0), placeholder: true, review: true };
    for (let m = 0; m < MOMO.MONTHS && left > 0; m++) {
      const v = Math.min(MOMO.CHUNK, left);
      entry.months[m] = v;
      left -= v;
    }
    entries.push(entry);
  }
  return entries;
}

function momoGapNote_(p, gap) {
  return [MOMO_NOTE,
    'Money received without an SMS: ' + gap.toLocaleString() + ' RWF in total.',
    'The balance in the SMS of ' + p.name + ' (' + Number(p.amount).toLocaleString() + ' RWF) was that much',
    'higher than the previous SMS balance plus this payment.',
    MOMO_GAP_LINE + p.prevDate + ' and ' + p.date,
    '', 'Find the payer in the MTN statement, then replace this name, add the email and clear the orange.',
  ].join('\n');
}

/** Unknown rows still waiting for a payer whose missing time window contains [date] ("yyyy-MM-dd HH:mm:ss"). */
function momoUnknownRowsFor_(data, notes, date) {
  const out = [];
  if (!date) return out;
  data.forEach((r, i) => {
    if (String(r[MOMO.COL.NAME - 1]).indexOf(MOMO.UNKNOWN) !== 0) return;
    const m = new RegExp(MOMO_GAP_LINE + '(.+?) and (.+)$', 'm').exec(String(notes[i] || ''));
    if (m && date > m[1] && date < m[2]) out.push(i); // strictly between: not the payment that revealed it
  });
  return out;
}

function momoRowTotal_(r) {
  let total = 0;
  for (let m = 0; m < MOMO.MONTHS; m++) total += Number(r[MOMO.COL.MONTH1 - 1 + m]) || 0;
  return total;
}

/** Row for the next record: after the last named row, skipping one row when the month changes. */
function momoNextRow_(sheet, data, day, tz) {
  let last = -1;
  for (let i = data.length - 1; i >= 0; i--) {
    if (String(data[i][MOMO.COL.NAME - 1]).trim()) { last = i; break; }
  }
  let idx = last + 1;
  if (last >= 0) {
    const prev = data[last][MOMO.COL.DATE - 1];
    if (prev instanceof Date && Utilities.formatDate(prev, tz, 'yyyyMM') !== Utilities.formatDate(day, tz, 'yyyyMM')) idx++;
  }
  momoEnsureRows_(sheet, data, idx);
  return idx + 2;
}

/** When the pre-filled rows run out, adds rows like the last one (#, INV NO and Tot_Amount carried on). */
function momoEnsureRows_(sheet, data, idx) {
  const width = MOMO.COL.LINK;
  while (data.length <= idx) {
    const src = data.length + 1;
    const dst = src + 1;
    if (dst > sheet.getMaxRows()) sheet.insertRowsAfter(sheet.getMaxRows(), 20);
    sheet.getRange(src, 1, 1, width).copyTo(sheet.getRange(dst, 1, 1, width));
    sheet.getRange(dst, MOMO.COL.DATE, 1, 2 + MOMO.MONTHS).clearContent();
    sheet.getRange(dst, MOMO.COL.SENT, 1, width - MOMO.COL.SENT + 1).clearContent();
    sheet.getRange(dst, MOMO.COL.NAME).clearNote().setBackground(null);
    const num = (Number(data.length ? data[data.length - 1][0] : 0) || dst - 2) + 1;
    sheet.getRange(dst, MOMO.COL.NUM).setValue(num);
    const blank = new Array(width).fill('');
    blank[0] = num;
    data.push(blank);
  }
}

function momoNote_(p, entry, lookup) {
  const lines = [MOMO_NOTE, 'Paid by: ' + p.name + (p.phone ? ' (' + p.phone + ')' : ''),
    'Amount received: ' + Number(p.amount).toLocaleString() + ' RWF'];
  if (p.ftId) lines.push('FT Id: ' + p.ftId);
  if (p.message) lines.push('Message: ' + p.message);
  if (entry.placeholder) lines.push('', 'Part of this payment is for another student - replace this name and add their email.');
  else if (entry.review) lines.push('', 'Not a multiple of 5,000 - please check.');
  if (lookup && lookup.email) lines.push('', 'Email found in the CMU directory - please confirm.');
  else if (lookup && lookup.candidates.length) lines.push('', 'Email: several people match:', ...lookup.candidates);
  else if (lookup && lookup.error) lines.push('', 'Email look-up failed: ' + lookup.error);
  return lines.join('\n');
}

// --- matching

function momoWords_(s) {
  return String(s || '').toLowerCase().split(/[^a-zÀ-ɏ']+/).filter(w => w);
}

/** Same student if the names match in any order, or one name's words (at least 2) are all in the other. */
function momoSameName_(a, b) {
  const wa = momoWords_(a);
  const wb = momoWords_(b);
  if (!wa.length || !wb.length) return false;
  const [small, big] = wa.length <= wb.length ? [wa, wb] : [wb, wa];
  const set = new Set(big);
  return small.every(w => set.has(w)) && (small.length >= 2 || small.length === big.length);
}

function momoFindEmail_(data, name) {
  for (let i = data.length - 1; i >= 0; i--) {
    const email = String(data[i][MOMO.COL.EMAIL - 1] || '').trim();
    if (email && momoSameName_(data[i][MOMO.COL.NAME - 1], name)) return email;
  }
  return '';
}

/**
 * Finds a student's email in the CMU Google directory, the way Gmail's "To" box does: the full name
 * first, then pairs of its words (like deleting extra names until the right person pops up).
 * Only @andrew.cmu.edu people sharing at least two name words count; a tie is reported, never guessed.
 */
function momoDirectoryLookup_(name) {
  const result = { email: '', candidates: [], error: '' };
  if (typeof People === 'undefined') {
    result.error = 'add the People API under Services in Apps Script';
    return result;
  }
  const words = Array.from(new Set(momoWords_(name).filter(w => w.length > 1)));
  if (words.length < 2) return result;
  const queries = [words.join(' ')];
  for (let i = 0; i < words.length; i++) {
    for (let j = i + 1; j < words.length; j++) queries.push(words[i] + ' ' + words[j]);
  }
  const domain = '@' + MOMO.EMAIL_DOMAIN;
  for (const query of queries) {
    let people;
    try {
      people = People.People.searchDirectoryPeople({
        query: query, readMask: 'names,emailAddresses', sources: ['DIRECTORY_SOURCE_TYPE_DOMAIN_PROFILE'], pageSize: 20,
      }).people || [];
    } catch (err) {
      result.error = String((err && err.message) || err);
      return result;
    }
    // email -> how many of the SMS name's words the directory name shares
    const scores = new Map();
    people.forEach(person => {
      const email = ((person.emailAddresses || []).map(e => String(e.value || '').toLowerCase())
        .find(v => v.endsWith(domain))) || '';
      if (!email) return;
      const shared = new Set();
      (person.names || []).forEach(n => {
        const nameWords = new Set(momoWords_([n.displayName, n.givenName, n.familyName, n.middleName].join(' ')));
        words.forEach(w => { if (nameWords.has(w)) shared.add(w); });
      });
      if (shared.size >= 2) scores.set(email, Math.max(scores.get(email) || 0, shared.size));
    });
    if (!scores.size) continue;
    const best = Math.max(...scores.values());
    const top = [...scores.keys()].filter(e => scores.get(e) === best);
    if (top.length === 1) result.email = top[0];
    else result.candidates = top;
    return result;
  }
  return result;
}

function momoSameDay_(cell, day, tz) {
  return cell instanceof Date && Utilities.formatDate(cell, tz, 'yyyyMMdd') === Utilities.formatDate(day, tz, 'yyyyMMdd');
}

/** "2026-10-28 21:23:33" -> that day at midnight in the sheet's time zone (a plain date cell). */
function momoParseDay_(s, tz) {
  const m = /^(\d{4}-\d{2}-\d{2})/.exec(String(s || ''));
  return m ? Utilities.parseDate(m[1] + ' 00:00:00', tz, 'yyyy-MM-dd HH:mm:ss') : null;
}

// --- log

function momoLogSheet_(ss) {
  let log = ss.getSheetByName(MOMO.LOG_SHEET);
  if (!log) {
    log = ss.insertSheet(MOMO.LOG_SHEET);
    log.appendRow(['Logged at', 'Key', 'FT Id', 'SMS date', 'Name', 'Amount', 'Result', 'Rows']);
    log.setFrozenRows(1);
    log.getRange(1, 1, 1, 8).setFontWeight('bold');
    log.getRange('B:C').setNumberFormat('@');
    log.hideSheet();
  }
  return log;
}

function momoLoggedKeys_(log) {
  const n = log.getLastRow() - 1;
  return new Set(n > 0 ? log.getRange(2, 2, n, 1).getValues().map(r => String(r[0])) : []);
}

function momoLog_(log, p, result, rows) {
  log.appendRow([new Date(), String(p.key || ''), String(p.ftId || ''), p.date || '', p.name || '',
    Number(p.amount) || 0, result, rows]);
}

function momoReply_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
