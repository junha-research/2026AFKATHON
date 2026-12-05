declare module '*shared/document.mjs' {
  export function isValidIdea(idea: string): boolean;
  export function renderDocument(
    document: import('./psstApi').ApiDocument,
    config: { version: string; slots: import('./psstApi').ApiSummarySlot[] },
  ): import('./psstApi').RenderedDocument;
}
