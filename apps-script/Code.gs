const TAB = 'Sheet1';
const HEADERS = ['date', 'amount', 'petrol price', 'litres', 'bunk', 'km', 'pridicuted km', 'type'];
const ID_HEADER = 'App entry ID';
const ODOMETER_HEADER = 'Odometer km';

// Run once from the Apps Script editor in the Google Sheet.
function setup() {
  const book = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = book.getSheetByName(TAB);
  checkSheet(sheet);
  if (sheet.getMaxColumns() < 9) sheet.insertColumnsAfter(sheet.getMaxColumns(), 9 - sheet.getMaxColumns());
  const properties = PropertiesService.getScriptProperties();
  const key = properties.getProperty('WRITE_KEY') ||
    Utilities.getUuid().replace(/-/g, '') + Utilities.getUuid().replace(/-/g, '');
  const header = sheet.getRange('I1');
  if (!header.getValue() && sheet.getRange(1, 9, sheet.getLastRow(), 1).getValues().some(row => row[0] !== '')) {
    throw Error('Column I already has data. Move it before running setup.');
  }
  header.setValue(ID_HEADER);
  sheet.hideColumns(9);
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
  if (entry.action === 'check') {
    try {
      const sheet = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID')).getSheetByName(TAB);
      checkSheet(sheet);
      if (sheet.getRange('I1').getValue() !== ID_HEADER) throw Error('Run setup again.');
      return reply({ok: true, odometerSupported: true});
    } catch (error) {
      console.error(String(error));
      return reply({error: 'Run setup in the Google Sheet and check the Apps Script execution log.'});
    }
  }
  if (entry.action === 'latest') {
    try {
      const sheet = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID')).getSheetByName(TAB);
      checkSheet(sheet);
      if (sheet.getRange('I1').getValue() !== ID_HEADER) throw Error('Run setup again.');
      return latestFillUp(sheet);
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
  try {
    const sheet = SpreadsheetApp.openById(props.getProperty('SPREADSHEET_ID')).getSheetByName(TAB);
    checkSheet(sheet);
    if (sheet.getRange('I1').getValue() !== ID_HEADER) throw Error('App entry column is missing.');
    const occupiedThrough = sheet.getLastRow();
    const last = lastFillUpRow(sheet, occupiedThrough);
    if (last > 1) {
      const existing = sheet.getRange(2, 9, last - 1, 1).createTextFinder(entry.id).matchEntireCell(true).findNext();
      if (existing) return savedRow(sheet, existing.getRow());
    }
    const row = last + 1;
    let distanceFormula = '=D' + row + '*45';
    if (hasOdometer) {
      if (!prepareOdometerColumn(sheet, occupiedThrough)) {
        return reply({error: 'Column J is in use. Clear the odometer field to save this fill-up.', editEntry: true});
      }
      if (last > 1) {
        const previous = sheet.getRange(last, 10).getValue();
        const previousDate = sheet.getRange(last, 1).getValue();
        const previousSerial = previousDate instanceof Date
          ? dateSerial(Utilities.formatDate(previousDate, sheet.getParent().getSpreadsheetTimeZone(), 'yyyy-MM-dd'))
          : previousDate;
        if (Number.isFinite(previous) && entry.odometer > previous &&
            Number.isFinite(previousSerial) && date >= previousSerial) {
          distanceFormula = '=J' + row + '-J' + last;
        }
      }
    }
    if (row > sheet.getMaxRows()) sheet.insertRowsAfter(sheet.getMaxRows(), 1);
    sheet.getRange(row, 1).setNumberFormat('dd mmm yyyy');
    const values = [
      date, entry.amount, entry.price, '=B' + row + '/C' + row, literal(entry.bunk),
      distanceFormula, '=SUM($F$2:F' + row + ')', literal(entry.type), entry.id
    ];
    if (hasOdometer) values.push(entry.odometer);
    sheet.getRange(row, 1, 1, values.length).setValues([values]);
    SpreadsheetApp.flush();
    return savedRow(sheet, row);
  } catch (error) {
    console.error(String(error));
    return reply({error: 'The sheet could not be updated. Check the Apps Script execution log and retry.'});
  } finally {
    lock.releaseLock();
  }
}

function latestFillUp(sheet) {
  for (let end = lastFillUpRow(sheet, sheet.getLastRow()); end > 1;) {
    const start = Math.max(2, end - 499);
    const values = sheet.getRange(start, 1, end - start + 1, 9).getValues();
    for (let index = values.length - 1; index >= 0; index--) {
      const [date, amount, price, , bunk, , , type, id] = values[index];
      if (!Number.isFinite(amount) || amount <= 0 || !Number.isFinite(price) || price <= 0) continue;
      const day = date instanceof Date
        ? Utilities.formatDate(date, sheet.getParent().getSpreadsheetTimeZone(), 'yyyy-MM-dd')
        : Number.isFinite(date)
          ? new Date((Math.floor(date) - 25569) * 86400000).toISOString().slice(0, 10)
          : String(date);
      if (!Number.isFinite(dateSerial(day))) continue;
      return reply(Object.assign(rowSummary(sheet, start + index), {
        entry: {date: day, amount, price, bunk: String(bunk), type: String(type), id: String(id)}
      }));
    }
    end = start - 1;
  }
  return reply({ok: true, entry: null});
}

function lastFillUpRow(sheet, occupiedThrough) {
  const includeOdometer = sheet.getMaxColumns() >= 10 &&
    sheet.getRange('J1').getValue() === ODOMETER_HEADER;
  // D, F and G can contain prefilled calculations below the fuel log.
  const inputColumns = includeOdometer ? [0, 1, 2, 4, 7, 8, 9] : [0, 1, 2, 4, 7, 8];
  for (let end = occupiedThrough; end > 1;) {
    const start = Math.max(2, end - 499);
    const range = sheet.getRange(start, 1, end - start + 1, includeOdometer ? 10 : 9);
    const values = range.getValues();
    const formulas = range.getFormulas();
    for (let index = values.length - 1; index >= 0; index--) {
      if (inputColumns.some(col => values[index][col] !== '' || formulas[index][col] !== '')) {
        return start + index;
      }
    }
    end = start - 1;
  }
  return 1;
}

function prepareOdometerColumn(sheet, last) {
  if (sheet.getMaxColumns() < 10) {
    sheet.insertColumnsAfter(sheet.getMaxColumns(), 10 - sheet.getMaxColumns());
  }
  const header = sheet.getRange('J1');
  if (header.getValue() === ODOMETER_HEADER && !header.getFormula()) return true;
  const column = sheet.getRange(1, 10, last, 1);
  if (column.getValues().some(row => row[0] !== '') ||
      column.getFormulas().some(row => row[0] !== '')) return false;
  header.setValue(ODOMETER_HEADER);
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
    odometerUsed: /^=J\d+-J\d+$/.test(values.getFormulas()[0][0])
  };
}

function checkSheet(sheet) {
  if (!sheet || sheet.getRange('A1:H1').getDisplayValues()[0].some(
      (name, index) => String(name).trim().toLowerCase() !== HEADERS[index])) {
    throw Error('Expected the uploaded workbook’s petrol log in Sheet1, columns A–H.');
  }
  const header = sheet.getMaxColumns() >= 9 ? sheet.getRange('I1').getValue() : '';
  if (header && header !== ID_HEADER) throw Error('Column I already has a header.');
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
