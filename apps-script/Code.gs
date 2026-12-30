const TAB = '2026';
const NEXT_TAB = '2027';
const HEADERS = ['date', 'amount', 'petrol price', 'litres', 'bunk', 'km', 'predicted km', 'type'];
const ID_HEADER = 'App entry ID';
const ENTRY_METADATA = 'pitstop-fill-up';
const ODOMETER_HEADER = 'Odometer km';
const ACTUAL_ODOMETER_HEADER = 'Actual Odometer';

// Run once from the Apps Script editor in the Google Sheet.
function setup() {
  const book = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = baseSheet(book);
  checkSheet(sheet);
  const properties = PropertiesService.getScriptProperties();
  const key = properties.getProperty('WRITE_KEY') ||
    Utilities.getUuid().replace(/-/g, '') + Utilities.getUuid().replace(/-/g, '');
  properties.setProperties({SPREADSHEET_ID: book.getId(), WRITE_KEY: key});
  console.log('Android access key: ' + key);
}

function doPost(event) {
  let entry;
  try {
    if (!event.postData || event.postData.contents.length > 4096) throw Error();
    entry = JSON.parse(event.postData.contents);
    if (!entry || typeof entry !== 'object') throw Error();
  } catch (error) {
    return reply({error: 'Invalid request.'});
  }
  const props = PropertiesService.getScriptProperties();
  const key = props.getProperty('WRITE_KEY');
  if (!key || entry.key !== key) return reply({error: 'Check the access key and deployment.'});
  if (entry.action === 'recordService') return recordService(props, entry);
  if (entry.action === 'check') {
    try {
      const book = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID'));
      const next = book.getSheetByName(NEXT_TAB);
      if (next) checkSheet(next);
      else checkSheet(baseSheet(book));
      return reply({ok: true, odometerSupported: true});
    } catch (error) {
      console.error(String(error));
      return reply({error: 'Run setup in the Google Sheet and check the Apps Script execution log.'});
    }
  }
  if (entry.action === 'latest') {
    try {
      const book = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID'));
      const first = baseSheet(book);
      const next = book.getSheetByName(NEXT_TAB);
      if (next) checkSheet(next);
      const newest = next && latestFillUp(next);
      if (newest) return reply(newest);
      if (first) checkFuelHeaders(first, true);
      return reply((first && latestFillUp(first)) || {ok: true, entry: null});
    } catch (error) {
      console.error(String(error));
      return reply({error: 'The last fill-up could not be loaded.'});
    }
  }
  const date = dateSerial(entry.date);
  if (!Number.isFinite(date) || !Number.isFinite(entry.amount) || entry.amount <= 0 ||
      entry.amount > 10000000 || !Number.isFinite(entry.price) || entry.price < 0.01 ||
      entry.price > 10000000 || typeof entry.bunk !== 'string' || !entry.bunk.trim() ||
      entry.bunk.length > 120 || typeof entry.type !== 'string' || entry.type.length > 120 ||
      typeof entry.id !== 'string' || !/^[a-f0-9-]{36}$/.test(entry.id)) {
    return reply({error: 'Check the date, amount, price and station.'});
  }

  const hasOdometer = Object.prototype.hasOwnProperty.call(entry, 'odometer');
  if (hasOdometer && (!Number.isFinite(entry.odometer) || entry.odometer < 0 || entry.odometer > 10000000)) {
    return reply({error: 'Enter a valid odometer reading or leave it blank.', editEntry: true});
  }

  const lock = LockService.getScriptLock();
  if (!lock.tryLock(10000)) return reply({error: 'The sheet is busy. Retry the save.'});
  let step = 'opening the spreadsheet';
  try {
    const book = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID'));
    const first = baseSheet(book);
    const next = book.getSheetByName(NEXT_TAB);
    const sheet = entry.date.startsWith('2027-') && next ? next : first;
    step = 'checking the fuel log headers';
    checkSheet(sheet);
    const occupiedThrough = sheet.getLastRow();
    const last = lastFillUpRow(sheet, occupiedThrough);
    step = 'checking whether the fill-up already exists';
    const existing = findEntryRow(sheet, entry.id);
    const column = odometerColumn(sheet);
    if (existing && sheet.getRange(existing, 2).getValue() !== '') {
      if (hasOdometer && prepareOdometerColumn(sheet, occupiedThrough, column)) {
        const cell = sheet.getRange(existing, column);
        if (cell.getValue() === '' && !cell.getFormula()) {
          cell.setValue(entry.odometer);
          SpreadsheetApp.flush();
        }
      }
      return savedRow(sheet, existing);
    }
    // Pending requests from an older deployment may already be in the other tab.
    const other = sheet === first ? next : first;
    const prior = other && findEntryRow(other, entry.id);
    if (prior && other.getRange(prior, 2).getValue() !== '') return savedRow(other, prior);
    step = 'reading the opening distance';
    const carryForward = sheet.getName() === NEXT_TAB;
    if (carryForward && !Number.isFinite(sheet.getRange('G2').getValue())) {
      throw Error('2027!G2 must contain the opening lifetime kilometres.');
    }
    step = 'finding the next fuel log row';
    let row = existing || last + 1;
    if (!existing) {
      const reserved = new Set(entryMetadata(sheet).map(item => item.getLocation().getRow().getRow()));
      while (reserved.has(row)) row++;
    }
    const previousRow = existing ? lastFillUpRow(sheet, row - 1) : last;
    let distanceFormula = '=D' + row + '*45';
    if (hasOdometer) {
      step = 'preparing the odometer column';
      if (!prepareOdometerColumn(sheet, occupiedThrough, column)) {
        return reply({error: 'The odometer column is in use. Clear the odometer field to save this fill-up.', editEntry: true});
      }
      if (previousRow > 1) {
        const previous = sheet.getRange(previousRow, column).getValue();
        const previousDate = sheet.getRange(previousRow, 1).getValue();
        const previousSerial = previousDate instanceof Date
          ? dateSerial(Utilities.formatDate(previousDate, sheet.getParent().getSpreadsheetTimeZone(), 'yyyy-MM-dd'))
          : previousDate;
        if (Number.isFinite(previous) && entry.odometer > previous &&
            Number.isFinite(previousSerial) && date >= previousSerial) {
          const letter = String.fromCharCode(64 + column);
          distanceFormula = '=' + letter + row + '-' + letter + previousRow;
        }
      }
    }
    if (row > sheet.getMaxRows()) sheet.insertRowsAfter(sheet.getMaxRows(), row - sheet.getMaxRows());
    if (!existing) {
      step = 'saving retry metadata';
      sheet.getRange(row + ':' + row).addDeveloperMetadata(ENTRY_METADATA, entry.id);
      SpreadsheetApp.flush();
    }
    step = 'formatting the fill-up date';
    sheet.getRange(row, 1).setNumberFormat('dd mmm yyyy');
    const totalFormula = carryForward ? '=$G$2+SUM($F$3:F' + row + ')' : '=SUM($F$2:F' + row + ')';
    const values = [
      date, entry.amount, entry.price, '=B' + row + '/C' + row, literal(entry.bunk),
      distanceFormula, totalFormula, literal(entry.type)
    ];
    step = 'writing the fill-up row';
    sheet.getRange(row, 1, 1, values.length).setValues([values]);
    if (hasOdometer) sheet.getRange(row, column).setValue(entry.odometer);
    SpreadsheetApp.flush();
    step = 'reading the saved distance';
    return savedRow(sheet, row);
  } catch (error) {
    const detail = String(error && error.message ? error.message : error)
      .replace(/[A-Za-z0-9_-]{25,}/g, '[redacted]').replace(/\s+/g, ' ').slice(0, 240);
    const message = 'Save failed while ' + step + '. ' + detail;
    console.error(message);
    return reply({error: message});
  } finally {
    lock.releaseLock();
  }
}

function recordService(props, entry) {
  const date = dateSerial(entry.date);
  if (!/^[1-7]$/.test(String(entry.service)) || !Number.isFinite(date) ||
      !Number.isFinite(entry.odometer) || entry.odometer < 0 || entry.odometer > 10000000 ||
      !Number.isFinite(entry.amount) || entry.amount < 0 || entry.amount > 10000000) {
    return reply({error: 'Check the service date, odometer and amount.'});
  }

  const lock = LockService.getScriptLock();
  if (!lock.tryLock(10000)) return reply({error: 'The sheet is busy. Retry the service save.'});
  try {
    const sheet = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID')).getSheetByName('Services');
    if (!sheet || sheet.getLastRow() < 2) return reply({error: 'The Services tab or schedule is missing.'});
    const normalize = value => String(value).trim().toLowerCase().replace(/\s+/g, ' ');
    const headers = sheet.getRange(1, 1, 1, sheet.getLastColumn()).getDisplayValues()[0].map(normalize);
    const serviceColumn = headers.indexOf('service') + 1;
    if (!serviceColumn) return reply({error: 'Add a Service header to the Services tab.'});
    const labels = sheet.getRange(2, serviceColumn, sheet.getLastRow() - 1, 1).getDisplayValues();
    const service = new RegExp('^(?:service )?' + entry.service + '(?:st|nd|rd|th)?(?: service)?$');
    const matches = labels.map(([label], index) => service.test(normalize(label)) ? index + 2 : 0).filter(Boolean);
    if (matches.length !== 1) return reply({error: 'The Services tab must have exactly one matching service row.'});
    const row = matches[0];
    const fields = [
      {header: 'Service date', aliases: ['service date', 'completion date', 'completed date'], value: date, format: 'dd mmm yyyy'},
      {header: 'Odometer km', aliases: ['odometer km', 'actual odometer', 'actual odometer km'], value: entry.odometer},
      {header: 'Amount paid (₹)', aliases: ['amount paid (₹)', 'amount paid', 'service cost', 'service cost (₹)'], value: entry.amount},
      {header: 'Status', aliases: ['status', 'service status'], value: 'Completed'}
    ];
    for (const field of fields) {
      const found = headers.findIndex(name => field.aliases.includes(name));
      const column = found >= 0 ? found + 1 : headers.length + 1;
      if (found < 0) {
        if (column > sheet.getMaxColumns()) sheet.insertColumnsAfter(sheet.getMaxColumns(), 1);
        sheet.getRange(1, column).setValue(field.header);
        headers.push(normalize(field.header));
      }
      const cell = sheet.getRange(row, column);
      if (field.format) cell.setNumberFormat(field.format);
      cell.setValue(field.value);
    }
    SpreadsheetApp.flush();
    return reply({ok: true, row, serviceSaved: true});
  } catch (error) {
    console.error(String(error));
    return reply({error: 'Could not save to Services. Check Apps Script Executions.'});
  } finally {
    lock.releaseLock();
  }
}

function latestFillUp(sheet) {
  for (let end = lastFillUpRow(sheet, sheet.getLastRow()); end > 1;) {
    const start = Math.max(2, end - 499);
    const values = sheet.getRange(start, 1, end - start + 1, 8).getValues();
    for (let index = values.length - 1; index >= 0; index--) {
      const [date, amount, price, , bunk, , , type] = values[index];
      if (!Number.isFinite(amount) || amount <= 0 || !Number.isFinite(price) || price <= 0) continue;
      const day = date instanceof Date
        ? Utilities.formatDate(date, sheet.getParent().getSpreadsheetTimeZone(), 'yyyy-MM-dd')
        : Number.isFinite(date)
          ? new Date((Math.floor(date) - 25569) * 86400000).toISOString().slice(0, 10)
          : String(date);
      if (!Number.isFinite(dateSerial(day))) continue;
      const row = start + index;
      const metadata = entryMetadata(sheet).find(item => item.getLocation().getRow().getRow() === row);
      const id = metadata ? metadata.getValue() : legacyEntryIds(sheet) ? sheet.getRange(row, 9).getValue() : '';
      return Object.assign(rowSummary(sheet, row), {
        entry: {date: day, amount, price, bunk: String(bunk), type: String(type), id: String(id)}
      });
    }
    end = start - 1;
  }
  return null;
}

function lastFillUpRow(sheet, occupiedThrough) {
  const column = odometerColumn(sheet);
  const includeOdometer = sheet.getMaxColumns() >= column &&
    isOdometerHeader(sheet.getRange(1, column).getValue(), column);
  // Ignore prefilled calculations in D, F and G and monthly views farther right.
  const inputColumns = [0, 1, 2, 4, 7];
  if (legacyEntryIds(sheet)) inputColumns.push(8);
  if (includeOdometer) inputColumns.push(column - 1);
  for (let end = occupiedThrough; end > 1;) {
    const start = Math.max(2, end - 499);
    const range = sheet.getRange(start, 1, end - start + 1, includeOdometer ? Math.max(column, 9) : Math.min(sheet.getMaxColumns(), 9));
    const values = range.getValues();
    const formulas = range.getFormulas();
    for (let index = values.length - 1; index >= 0; index--) {
      if (inputColumns.some(col => values[index][col] !== '' || formulas[index][col] !== '')) {
        return start + index;
      }
    }
    end = start - 1;
  }
  return sheet.getName() === NEXT_TAB ? 2 : 1;
}

function baseSheet(book) {
  return book.getSheetByName(TAB) || book.getSheetByName('Sheet1');
}

function legacyEntryIds(sheet) {
  return sheet.getMaxColumns() >= 9 && sheet.getRange('I1').getValue() === ID_HEADER;
}

function entryMetadata(sheet, id) {
  const finder = sheet.createDeveloperMetadataFinder().withKey(ENTRY_METADATA)
    .withLocationType(SpreadsheetApp.DeveloperMetadataLocationType.ROW);
  return (id ? finder.withValue(id) : finder).find();
}

function findEntryRow(sheet, id) {
  const metadata = entryMetadata(sheet, id)[0];
  if (metadata) return metadata.getLocation().getRow().getRow();
  const last = sheet.getLastRow();
  if (!legacyEntryIds(sheet) || last < 2) return 0;
  const legacy = sheet.getRange(2, 9, last - 1, 1).createTextFinder(id).matchEntireCell(true).findNext();
  return legacy ? legacy.getRow() : 0;
}

function odometerColumn(sheet) {
  const width = Math.min(sheet.getMaxColumns(), 11);
  const headers = sheet.getRange(1, 1, 1, width).getDisplayValues()[0];
  for (let column = 9; column <= width; column++) {
    if (isOdometerHeader(headers[column - 1])) return column;
  }
  const preferred = legacyEntryIds(sheet) ? 10 : 9;
  for (let column = preferred; column <= 11; column++) {
    if (!headers[column - 1]) return column;
  }
  return 11;
}

function isOdometerHeader(value) {
  return [ODOMETER_HEADER, ACTUAL_ODOMETER_HEADER]
    .some(header => header.toLowerCase() === String(value).trim().toLowerCase());
}

function columnIsEmpty(sheet, column, last) {
  const range = sheet.getRange(1, column, last, 1);
  return range.getValues().every(row => row[0] === '') &&
    range.getFormulas().every(row => row[0] === '');
}

function prepareOdometerColumn(sheet, last, column) {
  if (sheet.getMaxColumns() < column) {
    sheet.insertColumnsAfter(sheet.getMaxColumns(), column - sheet.getMaxColumns());
  }
  const header = sheet.getRange(1, column);
  if (isOdometerHeader(header.getValue(), column) && !header.getFormula()) return true;
  if (!columnIsEmpty(sheet, column, Math.max(1, last))) return false;
  header.setValue(sheet.getName() === 'Sheet1' ? ODOMETER_HEADER : ACTUAL_ODOMETER_HEADER);
  return true;
}

function savedRow(sheet, row) {
  return reply(rowSummary(sheet, row));
}

function rowSummary(sheet, row) {
  const values = sheet.getRange(row, 6, 1, 2);
  const [distance, total] = values.getValues()[0];
  return {
    ok: true,
    row,
    predictedKm: Number.isFinite(total) ? total : null,
    distanceKm: Number.isFinite(distance) ? distance : null,
    odometerUsed: /^=([IJK])\d+-\1\d+$/.test(values.getFormulas()[0][0])
  };
}

function checkFuelHeaders(sheet, allowLegacyDateHeader) {
  if (!sheet || sheet.getRange('A1:H1').getDisplayValues()[0].some((name, index) => {
    const header = String(name).trim().toLowerCase();
    if (allowLegacyDateHeader && index === 0 && header === 'column 1') return false;
    if (index === 6 && header === 'pridicuted km') return false; // Original workbooks
    return header !== HEADERS[index];
  })) {
    throw Error('Check the fuel tab name and headers A–H against the Pitstop template.');
  }
}

function checkSheet(sheet) {
  checkFuelHeaders(sheet, sheet && sheet.getName() === TAB);
}

function literal(value) {
  return value ? "'" + value : '';
}

function dateSerial(value) {
  if (typeof value !== 'string' || !/^20\d\d-\d\d-\d\d$/.test(value)) return NaN;
  const date = new Date(value + 'T00:00:00Z');
  const time = date.getTime();
  if (!Number.isFinite(time) || date.toISOString().slice(0, 10) !== value) return NaN;
  return time / 86400000 + 25569;
}

function reply(payload) {
  return ContentService.createTextOutput(JSON.stringify(payload)).setMimeType(ContentService.MimeType.JSON);
}
