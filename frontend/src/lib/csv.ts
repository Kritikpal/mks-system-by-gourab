/** Excel runs a cell that starts with one of these as a formula, so such text is prefixed with an apostrophe. */
const FORMULA_START = /^[=+\-@\t\r]/;

function cell(value: string | number | null): string {
  const text = typeof value === "string" && FORMULA_START.test(value) ? `'${value}` : String(value ?? "");
  return `"${text.replaceAll('"', '""')}"`;
}

/** Saves rows as a CSV file. The leading mark tells Excel that the text is UTF-8. */
export function downloadCsv(fileName: string, rows: (string | number | null)[][]): void {
  const text = `\uFEFF${rows.map((row) => row.map(cell).join(",")).join("\r\n")}`;
  const url = URL.createObjectURL(new Blob([text], { type: "text/csv;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url)); // after the browser has started the download
}
