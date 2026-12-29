/** Reads an uploaded file into the text of the numbers box. */
export async function readLeadFile(file: File): Promise<{ text: string; ignored: number }> {
  const name = file.name.toLowerCase();
  if (name.endsWith('.xls')) {
    throw new Error('Old Excel files (.xls) are not supported. Save it as .xlsx and try again.');
  }
  if (!name.endsWith('.xlsx')) {
    return { text: await file.text(), ignored: 0 };
  }
  // Loaded only when an Excel file is chosen.
  const { default: readXlsxFile } = await import('read-excel-file/browser');
  let sheets;
  try {
    sheets = await readXlsxFile(file);
  } catch {
    throw new Error('Unable to read this Excel file.');
  }
  return phoneCells(sheets.flatMap((sheet) => sheet.data));
}

/**
 * Keeps the cells that could be phone numbers, leaving out headings, names and serial numbers. The
 * server still checks each one.
 */
export function phoneCells(rows: readonly (readonly unknown[])[]): {
  text: string;
  ignored: number;
} {
  const numbers: string[] = [];
  let ignored = 0;
  for (const cell of rows.flat()) {
    if (cell === null || cell === undefined || cell === '') {
      continue;
    }
    const value = typeof cell === 'string' || typeof cell === 'number' ? String(cell).trim() : '';
    if (value.replace(/[^0-9]/g, '').length >= 7) {
      numbers.push(value);
    } else {
      ignored += 1;
    }
  }
  return { text: numbers.join('\n'), ignored };
}
