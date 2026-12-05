import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from '../App';
import * as copilotService from '../services/copilotService';
import { STORAGE_KEY } from '../services/storage';

function assertNfr003Accessibility(container: HTMLElement) {
  const inputs = container.querySelectorAll('input, textarea');
  inputs.forEach((el) => {
    expect(el.getAttribute('placeholder')?.trim().length).toBeGreaterThan(0);
  });
  expect(container.querySelectorAll('[contenteditable="true"]').length).toBe(0);
  expect(container.querySelectorAll('select').length).toBe(0);

  const interactives = container.querySelectorAll('button, a[href], input, textarea');
  expect(interactives.length).toBeLessThanOrEqual(60);
}

describe('PSST AI 코파일럿 E2E UI 흐름 (FR-001 ~ FR-008, NFR-003)', () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.restoreAllMocks();
  });

  it('blocks empty/short input and runs full 3-step flow with Before -> After score gain and localStorage restore', async () => {
    const user = userEvent.setup();
    const { container, unmount } = render(<App />);

    // FR-001 & NFR-003: 첫 화면 비로그인 즉시 진입 + placeholder/interactive 제약 확인
    expect(screen.getByRole('button', { name: /예시 아이디어로 체험하기/i })).toBeInTheDocument();
    assertNfr003Accessibility(container);

    // 빈 입력 차단 확인
    await user.click(screen.getByRole('button', { name: /PSST 슬롯 분석 시작/i }));
    expect(screen.getByRole('alert')).toHaveTextContent(/창업 아이디어를 입력하거나 PDF 파일을 업로드해 주세요/i);

    // 1클릭 예시 체험 시작 -> Step 2 진입
    await user.click(screen.getByRole('button', { name: /예시 아이디어로 체험하기/i }));
    await waitFor(
      () => {
        expect(
          screen.getByRole('button', { name: /PSST 사업계획서 생성/i }),
        ).toBeInTheDocument();
      },
      { timeout: 3000 },
    );
    assertNfr003Accessibility(container);

    // Step 2: 웹 조사 실행 -> 출처 URL 및 [출처 확인됨] 배지 표시
    const researchBtns = screen.getAllByRole('button', { name: /AI 조사하기/i });
    await user.click(researchBtns[0]);
    await waitFor(
      () => {
        expect(screen.getAllByText('[출처 확인됨]').length).toBeGreaterThanOrEqual(1);
      },
      { timeout: 3000 },
    );

    // Step 2: 채팅 답변으로 빈칸 보완
    const chatInput = screen.getByPlaceholderText(/답변을 입력하면 선택한 PSST 슬롯에 자동 반영/i);
    await user.type(chatInput, '기존 수기 엑셀 발주는 실시간 날씨와 판매 패턴 반영이 불가능합니다.');
    await user.click(screen.getByRole('button', { name: /^반영$/i }));
    await waitFor(
      () => {
        expect(screen.getByText(/슬롯에 답변을 반영했습니다/i)).toBeInTheDocument();
      },
      { timeout: 3000 },
    );

    // Step 3: PSST 사업계획서 생성
    await user.click(screen.getByRole('button', { name: /PSST 사업계획서 생성/i }));
    await waitFor(
      () => {
        expect(
          screen.getAllByRole('button', { name: /채점표로 평가하기/i }).length,
        ).toBeGreaterThanOrEqual(1);
      },
      { timeout: 3000 },
    );
    assertNfr003Accessibility(container);

    // 섹션 복사 피드백 확인 (FR-007)
    const writeTextMock = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: writeTextMock },
      configurable: true,
    });
    const copyBtns = screen.getAllByRole('button', { name: /섹션 복사/i });
    await user.click(copyBtns[0]);
    expect(writeTextMock).toHaveBeenCalledTimes(1);
    expect(await screen.findByText(/복사 완료/i)).toBeInTheDocument();

    // 채점 실행 (FR-005)
    await user.click(
      screen.getAllByRole('button', { name: /채점표로 평가하기/i })[0],
    );
    await waitFor(
      () => {
        expect(screen.getByText(/강원창경 추상화 심사 기준 총점/i)).toBeInTheDocument();
      },
      { timeout: 3000 },
    );

    // 원클릭 개선 반영 + 재채점 -> Before -> After 표시 확인 (FR-006)
    const applyBtns = screen.getAllByRole('button', { name: /원클릭 반영/i });
    await user.click(applyBtns[0]);
    await waitFor(
      () => {
        expect(screen.getByRole('button', { name: /실행 취소/i })).toBeInTheDocument();
      },
      { timeout: 3000 },
    );

    // 채팅으로 특정 섹션 수정 요청 (FR-006)
    const sectionChatInput = screen.getByPlaceholderText(/섹션 수정 요청/i);
    await user.type(sectionChatInput, '초기 파일럿 매장 10곳 검증 계획을 추가해줘');
    await user.click(screen.getByRole('button', { name: /수정 반영/i }));
    await waitFor(
      () => {
        expect(screen.getAllByText(/초기 파일럿 매장 10곳 검증 계획/i).length).toBeGreaterThanOrEqual(1);
      },
      { timeout: 3000 },
    );

    await user.click(screen.getByRole('button', { name: /지금 재채점/i }));
    await waitFor(
      () => {
        expect(screen.getByText(/Before → After 점수 변화/i)).toBeInTheDocument();
      },
      { timeout: 3000 },
    );

    // FR-008: localStorage 저장 확인 및 리마운트 복원 검증
    expect(window.localStorage.getItem(STORAGE_KEY)).not.toBeNull();
    unmount();

    render(<App />);
    expect(screen.getByText(/Before → After 점수 변화/i)).toBeInTheDocument();

    // FR-008: 새 프로젝트 시작 -> 확인 -> 초기화
    await user.click(screen.getByRole('button', { name: /새 프로젝트 시작/i }));
    await user.click(screen.getByRole('button', { name: /삭제하고 새로 시작/i }));
    expect(screen.getByRole('button', { name: /예시 아이디어로 체험하기/i })).toBeInTheDocument();
    expect(window.localStorage.getItem(STORAGE_KEY)).toBeNull();
  });

  it('extracts PDF idea into Step 1 textarea, shows attachment metadata, and clears attachment', async () => {
    const user = userEvent.setup();
    const parseSpy = vi
      .spyOn(copilotService, 'parseIdeaPdf')
      .mockResolvedValue({
        extractedText:
          '소상공인 매장 식자재 폐기 절감을 위한 POS 연동 자동 발주 SaaS 사업 아이디어입니다.',
        meta: {
          fileName: 'startup-idea.pdf',
          fileSize: 4096,
          pageCount: 3,
          extractedLength: 48,
        },
      });

    render(<App />);

    const fileInput = screen.getByLabelText(/사업 아이디어 PDF 파일 업로드/i);
    const pdfFile = new File(['%PDF-1.4'], 'startup-idea.pdf', {
      type: 'application/pdf',
    });

    await user.upload(fileInput, pdfFile);

    await waitFor(() => {
      expect(parseSpy).toHaveBeenCalledTimes(1);
    });

    expect(
      await screen.findByText(/startup-idea\.pdf/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/3페이지 · 4KB · 48자 추출/i)).toBeInTheDocument();

    const textarea = screen.getByLabelText(/나의 사업 아이디어/i) as HTMLTextAreaElement;
    expect(textarea.value).toContain('소상공인 매장 식자재 폐기 절감');

    await user.click(screen.getByRole('button', { name: /첨부 지우기/i }));
    expect(screen.queryByText(/startup-idea\.pdf/i)).not.toBeInTheDocument();
  });

  it('updates right-side live PSST preview immediately while typing in Step 1 and editing slots in Step 2', async () => {
    const user = userEvent.setup();
    render(<App />);

    const livePreview1 = screen.getByRole('region', { name: /실시간 PSST 미리보기/i });
    expect(within(livePreview1).getByText(/입력 대기 중/i)).toBeInTheDocument();

    const ideaBox = screen.getByLabelText(/나의 사업 아이디어/i);
    await user.type(ideaBox, '반려동물 맞춤 영양 식단 정기 구독 서비스');

    expect(
      within(livePreview1).getAllByText(/반려동물 맞춤 영양 식단 정기 구독 서비스/i).length,
    ).toBeGreaterThanOrEqual(1);

    await user.click(screen.getByRole('button', { name: /PSST 슬롯 분석 시작/i }));
    await waitFor(
      () => {
        expect(screen.getByRole('button', { name: /PSST 사업계획서 생성/i })).toBeInTheDocument();
      },
      { timeout: 3000 },
    );

    const livePreview2 = screen.getByRole('region', { name: /실시간 PSST 미리보기/i });
    const slotTextarea = screen.getByLabelText(/핵심 고객 문제 및 현장 페인포인트 내용/i);
    await user.clear(slotTextarea);
    await user.type(slotTextarea, '반려견 알레르기 사료 선택이 어렵습니다.');

    expect(
      within(livePreview2).getByText(/반려견 알레르기 사료 선택이 어렵습니다\./i),
    ).toBeInTheDocument();
  });
});
