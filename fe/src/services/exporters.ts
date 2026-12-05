import type { Paragraph as DocxParagraph, Table as DocxTable } from 'docx';
import { PSST_CATEGORY_ORDER } from '../data/psstSchema';
import type { PsstDocument, PsstSectionDoc } from '../types/psst';

function safeFileName(title: string): string {
  const cleaned = title
    .replace(/[^a-zA-Z0-9가-힣\s_-]/g, '')
    .trim()
    .replace(/\s+/g, '_');
  return cleaned || 'PSST_사업계획서';
}

export function formatSectionForClipboard(section: PsstSectionDoc): string {
  const lines: string[] = [
    `[${section.code}]`,
    section.summary,
    '',
    '■ 세부 항목',
    ...section.bullets.map((b) => `- ${b}`),
    '',
    `■ ${section.table.caption}`,
    `| ${section.table.headers.join(' | ')} |`,
    ...section.table.rows.map((r) => `| ${r.join(' | ')} |`),
  ];

  const verified = section.sources.filter((s) => s.badge === '출처 확인됨');
  if (verified.length > 0) {
    lines.push('', '■ 참고 출처');
    verified.forEach((s) => lines.push(`- ${s.title}: ${s.url}`));
  }

  return lines.join('\n');
}

export function buildMarkdownDocument(doc: PsstDocument): string {
  const lines: string[] = [
    `# ${doc.projectTitle} — PSST 사업계획서`,
    '',
    `> ${doc.oneLineSummary}`,
    '',
    '## 목차',
    ...PSST_CATEGORY_ORDER.map((k) => `- ${doc.sections[k].code}`),
    '- 참고 출처 부록',
    '',
  ];

  for (const key of PSST_CATEGORY_ORDER) {
    const section = doc.sections[key];
    lines.push(`## ${section.code}`, '', section.summary, '');
    lines.push('### 세부 구성 내용');
    section.bullets.forEach((b) => lines.push(`- ${b}`));
    lines.push('', `### ${section.table.caption}`);
    lines.push(`| ${section.table.headers.join(' | ')} |`);
    lines.push(`| ${section.table.headers.map(() => '---').join(' | ')} |`);
    section.table.rows.forEach((row) => {
      lines.push(`| ${row.map((cell) => cell.replace(/\|/g, '\\|')).join(' | ')} |`);
    });
    lines.push('');
  }

  const verifiedRefs = doc.references.filter((r) => r.badge === '출처 확인됨');
  lines.push('## 참고 출처 부록 ([출처 확인됨])');
  if (verifiedRefs.length === 0) {
    lines.push('- 검증된 외부 출처 URL이 아직 첨부되지 않았습니다.');
  } else {
    verifiedRefs.forEach((ref, idx) => {
      lines.push(`${idx + 1}. **${ref.title}** — ${ref.url} (${ref.snippet})`);
    });
  }

  return lines.join('\n');
}

export function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function downloadMarkdown(doc: PsstDocument): void {
  const md = buildMarkdownDocument(doc);
  const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' });
  triggerBlobDownload(blob, `${safeFileName(doc.projectTitle)}_PSST.md`);
}

export async function generateDocxBlob(doc: PsstDocument): Promise<Blob> {
  const {
    AlignmentType,
    BorderStyle,
    Document,
    HeadingLevel,
    Packer,
    Paragraph,
    Table,
    TableCell,
    TableRow,
    TextRun,
    WidthType,
  } = await import('docx');

  const children: Array<DocxParagraph | DocxTable> = [
    new Paragraph({
      text: `${doc.projectTitle}`,
      heading: HeadingLevel.TITLE,
      spacing: { after: 120 },
    }),
    new Paragraph({
      children: [
        new TextRun({
          text: `정부지원사업 표준 PSST 사업계획서 초안 | 생성일: ${new Date(doc.generatedAt).toLocaleDateString('ko-KR')}`,
          color: '475569',
          size: 20,
        }),
      ],
      spacing: { after: 200 },
    }),
    new Paragraph({
      text: '목차',
      heading: HeadingLevel.HEADING_1,
      spacing: { before: 120, after: 80 },
    }),
    ...PSST_CATEGORY_ORDER.map(
      (k) =>
        new Paragraph({
          text: doc.sections[k].code,
          bullet: { level: 0 },
        }),
    ),
    new Paragraph({
      text: '참고 출처 부록',
      bullet: { level: 0 },
      spacing: { after: 200 },
    }),
  ];

  for (const key of PSST_CATEGORY_ORDER) {
    const section = doc.sections[key];
    children.push(
      new Paragraph({
        text: section.code,
        heading: HeadingLevel.HEADING_1,
        spacing: { before: 280, after: 100 },
      }),
      new Paragraph({
        text: section.summary,
        spacing: { after: 120 },
      }),
    );

    section.bullets.forEach((bulletText) => {
      children.push(
        new Paragraph({
          text: bulletText,
          bullet: { level: 0 },
          spacing: { after: 60 },
        }),
      );
    });

    children.push(
      new Paragraph({
        children: [
          new TextRun({
            text: section.table.caption,
            bold: true,
            size: 22,
          }),
        ],
        spacing: { before: 140, after: 80 },
      }),
    );

    const headerRow = new TableRow({
      tableHeader: true,
      children: section.table.headers.map(
        (h) =>
          new TableCell({
            shading: { fill: 'EFF6FF' },
            children: [
              new Paragraph({
                alignment: AlignmentType.LEFT,
                children: [new TextRun({ text: h, bold: true, size: 20 })],
              }),
            ],
          }),
      ),
    });

    const dataRows = section.table.rows.map(
      (row) =>
        new TableRow({
          children: row.map(
            (cell) =>
              new TableCell({
                children: [
                  new Paragraph({
                    children: [new TextRun({ text: cell, size: 19 })],
                  }),
                ],
              }),
          ),
        }),
    );

    children.push(
      new Table({
        width: { size: 100, type: WidthType.PERCENTAGE },
        borders: {
          top: { style: BorderStyle.SINGLE, size: 4, color: 'CBD5E1' },
          bottom: { style: BorderStyle.SINGLE, size: 4, color: 'CBD5E1' },
          left: { style: BorderStyle.SINGLE, size: 4, color: 'CBD5E1' },
          right: { style: BorderStyle.SINGLE, size: 4, color: 'CBD5E1' },
          insideHorizontal: { style: BorderStyle.SINGLE, size: 4, color: 'E2E8F0' },
          insideVertical: { style: BorderStyle.SINGLE, size: 4, color: 'E2E8F0' },
        },
        rows: [headerRow, ...dataRows],
      }),
    );
  }

  const verifiedRefs = doc.references.filter((r) => r.badge === '출처 확인됨');
  children.push(
    new Paragraph({
      text: '참고 출처 부록 ([출처 확인됨])',
      heading: HeadingLevel.HEADING_1,
      spacing: { before: 280, after: 100 },
    }),
  );

  if (verifiedRefs.length === 0) {
    children.push(
      new Paragraph({
        text: '검증된 외부 출처 URL이 아직 첨부되지 않았습니다.',
      }),
    );
  } else {
    verifiedRefs.forEach((ref, idx) => {
      children.push(
        new Paragraph({
          text: `${idx + 1}. ${ref.title} — ${ref.url} (${ref.snippet})`,
          spacing: { after: 60 },
        }),
      );
    });
  }

  const wordDoc = new Document({
    sections: [{ children }],
  });

  return Packer.toBlob(wordDoc);
}

export async function downloadDocx(doc: PsstDocument): Promise<void> {
  const blob = await generateDocxBlob(doc);
  triggerBlobDownload(blob, `${safeFileName(doc.projectTitle)}_PSST.docx`);
}
