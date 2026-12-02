# Phantom Office Viewer
`dev.phantom.office-viewer` · [한국어](./KOR.md)

Opens Word, Excel and PowerPoint files read-only in an editor tab instead of the "binary file" notice:

- **Spreadsheets** (`xlsx`, `xls`): one tab per sheet, each a table with spreadsheet column letters. Cells show their
  value as Excel displays it (number and date formats applied, formulas evaluated).
- **Documents** (`docx`, `doc`): paragraphs and tables in order; images embedded in a `docx` are shown where they
  appear. Old `doc` files show their paragraph text.
- **Presentations** (`pptx`, `ppt`): each slide drawn as a picture, with its text below.

Files are read with [Apache POI](https://poi.apache.org/) (Apache 2.0) on a background thread when the tab opens. The
plugin never writes the file, has no startup work and makes no network requests. Encrypted files show an error.
