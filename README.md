# PSST AI Business Plan Copilot

🏆 **2nd Prize Winner — Google Developer Groups AFKathon 2026**

An AI-powered copilot for creating government-compliant PSST business plans for Korean startup funding programs. Built at the AFKathon hackathon on December 5-6, 2026 using a "Ralphthon" format: three cycles of 20 minutes instructing AI coding agents followed by 40 minutes away from keyboard while the agents worked.

## Overview

PSST (Problem-Solution-Scale-up-Team) is the standard business plan framework required for Korean government startup funding programs such as 예비창업패키지 (Pre-Startup Package) and 초기창업패키지 (Early-Stage Startup Package). Creating these plans is challenging for first-time entrepreneurs who must structure their ideas according to strict evaluation criteria.

This AI copilot solves that problem by:

- **Analyzing** raw business ideas and extracting PSST components
- **Researching** market data with real-time web search and source citations
- **Generating** structured business plan documents following government standards
- **Evaluating** plans against official grading rubrics with detailed feedback
- **Improving** plans through one-click suggestions and iterative refinement

All processing happens client-side or in-memory — no user data is stored on servers, protecting sensitive business ideas.

## Key Features

### 🎯 Guided PSST Structure Extraction
- Analyzes business ideas to identify and fill the 4 PSST categories
- Automatically detects which information is complete vs. needs clarification
- Guides users through filling gaps via conversational prompts

### 🔍 Real-Time Web Research with Citations
- Performs web searches to validate market size, competitors, and trends
- Returns results with source URLs and reliability badges
- Prevents AI hallucination by marking unverified data as "User Input Required"

### 📄 Document Generation
- Generates complete business plans in government-standard PSST format
- Outputs to DOCX, Markdown, or print-ready HTML/PDF
- Preserves tables, bullet points, and reference citations

### ✅ Automated Evaluation & Grading
- Scores plans against abstracted government evaluation rubrics
- Provides item-by-item feedback with quoted evidence from the document
- Calculates scores out of 100 points across 8 criteria

### 🔄 Iterative Improvement
- Suggests specific improvements for each low-scoring criterion
- One-click application of AI suggestions to target sections
- Before/After score comparison to track progress

### 🛡️ Privacy-First Architecture
- No login required — instant access via web browser
- All plan data stored in browser localStorage only
- API keys managed server-side; user ideas never persisted in databases

## Tech Stack

### Backend
- **Spring Boot 3.4.5** (Java 21) — REST API server
- **Apache POI** — DOCX generation
- **Apache PDFBox** — PDF text extraction
- **Virtual Threads** — Concurrent AI request handling
- **Caffeine Cache** — In-memory rate limiting

### AI Layer
- **Node.js 22** — AI workflow orchestration server
- **Google Gemini 2.5 Flash** — LLM for analysis, grading, and generation
- **Search Grounding API** — Real-time web research with citations
- **OpenRouter** — Alternative LLM provider support

### Frontend
- **React 19** — UI framework
- **TypeScript** — Type safety
- **Vite** — Build tool and dev server
- **Tailwind CSS 4** — Styling
- **Lucide React** — Icons
- **docx.js** — Client-side DOCX export
- **PDF.js** — Client-side PDF parsing

### Data & Configuration
- **JSON Schema** — PSST slot definitions and evaluation rubrics
- **Zod** — Runtime schema validation
- **Environment Variables** — API keys and configuration

## Architecture

```mermaid
flowchart TB
    subgraph Client["Browser (React)"]
        UI[User Interface]
        LS[localStorage]
    end
    
    subgraph Backend["Spring Boot Backend :9999"]
        API[REST API Layer]
        Router[AI Engine Router]
        Schema[Schema Registry]
        Export[Document Export]
    end
    
    subgraph AI["AI Server (Node.js :3000)"]
        Analyze[Idea Analysis]
        Research[Web Research]
        Draft[Document Generation]
        Grade[Evaluation Engine]
    end
    
    subgraph External["External Services"]
        Gemini[Google Gemini API]
        Search[Search Grounding]
    end
    
    UI -->|API Requests| API
    API --> Router
    Router -->|Proxy Mode| AI
    Router -->|Direct Mode| Gemini
    AI --> Gemini
    AI --> Search
    Schema -->|Load Schemas| API
    API --> Export
    Export -->|DOCX/MD/HTML| UI
    UI <-->|Auto-save| LS
```

## Getting Started

### Prerequisites

- **Java 21+** (for backend)
- **Node.js 22+** (for AI server)
- **pnpm** (for frontend)
- **Google Gemini API key** or **OpenRouter API key**

### Setup

1. **Clone the repository**
```bash
git clone https://github.com/junha-research/2026AFKATHON.git
cd 2026AFKATHON
```

2. **Configure AI credentials**

Create `.env` file in the root directory:
```bash
# Option 1: Use Google Gemini (recommended)
GEMINI_API_KEY=your_gemini_api_key_here

# Option 2: Use OpenRouter
OPENROUTER_API_KEY=your_openrouter_key_here
OPENROUTER_MODEL=google/gemini-2.5-flash
```

3. **Start the AI server** (Terminal 1)
```bash
npm install
HOST=127.0.0.1 PORT=3000 npm start
```

4. **Start the backend** (Terminal 2)
```bash
cd backend
./gradlew bootRun
```

Backend runs on port `9999` by default. Configure via environment variables:
```bash
BACKEND_PORT=9999 AI_SERVER_URL=http://127.0.0.1:3000 ./gradlew bootRun
```

5. **Start the frontend** (Terminal 3)
```bash
cd fe
pnpm install
PSST_API_TARGET=http://127.0.0.1:9999 pnpm dev
```

Frontend opens at `http://localhost:5173`

### Quick Test

```bash
# Health check
curl http://localhost:9999/api/v1/health

# Analyze a sample idea
curl -X POST http://localhost:9999/api/v1/slots/extract \
  -H "Content-Type: application/json" \
  -d '{"idea": "AI-powered meal planning for reducing food waste in small cafes"}'
```

## Configuration

### Environment Variables

**AI Server (`ai/server.mjs`)**
- `HOST` — Server bind address (default: `127.0.0.1`)
- `PORT` — Server port (default: `3000`)
- `OPENROUTER_API_KEY` — OpenRouter API key
- `OPENROUTER_MODEL` — LLM model (default: `google/gemini-2.5-flash`)

**Backend (`backend/`)**
- `BACKEND_PORT` — Server port (default: `9999`)
- `AI_MODE` — AI engine mode: `auto`, `ai-server`, `gemini`, or `mock` (default: `auto`)
- `AI_SERVER_URL` — Node AI server URL (default: empty, falls back to Gemini or mock)
- `GEMINI_API_KEY` — Google Gemini API key
- `CORS_ALLOWED_ORIGINS` — Comma-separated allowed origins (supports wildcards)
- `STORAGE_EXPORT_DIR` — Directory for exported documents (default: `./storage/exports`)

**Frontend (`fe/`)**
- `PSST_API_TARGET` — Backend API URL for Vite proxy (default: `http://127.0.0.1:9999`)
- `VITE_API_BASE_URL` — Direct API base URL (optional, overrides proxy)

### AI Engine Modes

The backend automatically selects the AI engine based on configuration:

| `AI_MODE` | `AI_SERVER_URL` | `GEMINI_API_KEY` | Active Mode | Description |
|-----------|----------------|------------------|-------------|-------------|
| `auto` | Set | - | `ai-server` | Routes to Node.js AI server |
| `auto` | - | Set | `gemini` | Direct Gemini API calls |
| `auto` | - | - | `mock` | Offline demo mode (no real AI) |
| `ai-server` | Required | - | `ai-server` | Force Node.js server mode |
| `gemini` | - | Required | `gemini` | Force direct Gemini mode |
| `mock` | - | - | `mock` | Force mock mode |

## Project Structure

```
.
├── ai/                          # Node.js AI workflow server
│   ├── server.mjs              # Express server with /api/psst/* endpoints
│   ├── workflow.mjs            # Core PSST analysis and generation logic
│   ├── research.mjs            # Web search with citation extraction
│   ├── document.mjs            # Document rendering engine
│   └── contracts.mjs           # API contract definitions
│
├── backend/                     # Spring Boot REST API
│   ├── src/main/java/com/afkathon/psst/
│   │   ├── controller/         # REST endpoints (/api/v1/*, /api/*)
│   │   ├── service/            # Business logic and AI routing
│   │   ├── dto/                # Request/Response models
│   │   └── config/             # CORS, schema loading, Swagger
│   └── src/main/resources/
│       ├── application.yml     # Configuration
│       └── schemas/            # Embedded PSST schemas
│
├── fe/                          # React frontend
│   ├── src/
│   │   ├── components/         # UI components
│   │   ├── services/           # API client and business logic
│   │   ├── types/              # TypeScript types
│   │   └── App.tsx             # Main application
│   └── public/                 # Static assets
│
├── schemas/                     # Shared schema definitions
│   ├── psst-slots.json         # PSST slot structure (9 slots, 4 categories)
│   └── evaluation-rubric.json  # Grading criteria (8 items, 100 points)
│
├── docs/                        # Documentation
│   └── BE_API_SPEC.md          # Backend API specification
│
├── test/                        # Test files
└── PRD.md                       # Product Requirements Document (Korean)
```

### Key Files

- **`ai/server.mjs`** — AI workflow orchestration server
- **`backend/src/main/java/com/afkathon/psst/controller/PsstApiController.java`** — Main REST controller
- **`backend/src/main/java/com/afkathon/psst/service/SchemaRegistry.java`** — Schema loader and validator
- **`fe/src/services/copilotService.ts`** — Frontend API client
- **`schemas/psst-slots.json`** — Defines the 9 PSST slots across 4 categories (P, S1, S2, T)
- **`schemas/evaluation-rubric.json`** — Defines 8 evaluation criteria with scoring guidelines

## API Endpoints

### Core PSST Workflow (`/api/psst/*`)

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/psst/config` | Get PSST slot definitions and rubric version |
| `POST` | `/api/psst/analyze` | Analyze idea and extract PSST slots |
| `POST` | `/api/psst/research` | Perform web research with citations |
| `POST` | `/api/psst/draft` | Generate structured business plan document |
| `POST` | `/api/psst/grade` | Evaluate document against rubric |
| `POST` | `/api/psst/revise` | Revise specific section with AI suggestions |

### Extended API (`/api/v1/*`)

- **Meta & Bootstrap**: `/health`, `/bootstrap`, `/samples`, `/schemas/*`
- **Slot & Research**: `/slots/extract`, `/slots/chat`, `/slots/research` (+ `/stream` variants)
- **PSST & Improve**: `/psst/generate`, `/psst/improve/*` (+ `/stream` variants)
- **Evaluation**: `/evaluation/score` (+ `/stream` variant)
- **Export**: `/export/docx`, `/export/markdown`, `/export/print-html`, `/export/sections`

Full API documentation: [docs/BE_API_SPEC.md](docs/BE_API_SPEC.md)

Swagger UI: `http://localhost:9999/swagger-ui.html`

## Development

### Running Tests

**Backend (Java)**
```bash
cd backend
./gradlew test
```

**Root (Node.js)**
```bash
npm test
```

**Frontend (Vitest)**
```bash
cd fe
pnpm test
```

### Code Statistics

- **Java Backend**: 117 source files, ~5,000 lines of code
- **Node.js AI Server**: 11 modules, ~40KB
- **React Frontend**: TypeScript with strict type checking

### Building for Production

**Backend JAR**
```bash
cd backend
./gradlew build
java -jar build/libs/psst-copilot-backend-0.1.0.jar
```

**Frontend Static Build**
```bash
cd fe
pnpm build
# Output in fe/dist/
```

**Docker**
```bash
cd backend
docker build -t psst-copilot-backend .
docker run -p 9999:9999 \
  -e GEMINI_API_KEY=your_key \
  psst-copilot-backend
```

## Deployment

The project is designed for separate deployment of frontend and backend:

- **Frontend**: Deploy to Vercel, Netlify, or any static host
- **Backend**: Deploy to any Java hosting (AWS, GCP, Heroku, Railway)
- **AI Server**: Co-locate with backend or deploy separately

### Vercel Frontend Configuration

Create `fe/vercel.json`:
```json
{
  "rewrites": [
    { "source": "/api/:path*", "destination": "http://your-backend-url:9999/api/:path*" }
  ]
}
```

This proxies API calls server-side, avoiding CORS and mixed-content issues.

## Hackathon Context

Built during the **Google Developer Groups AFKathon 2026** (December 5-6, 2026) using a "Ralphthon" format—three cycles of 20 minutes instructing AI coding agents followed by 40 minutes away from keyboard—this project demonstrates:

- **Problem**: First-time entrepreneurs struggle to create government-compliant business plans
- **Solution**: AI-guided structured planning with real-time research and evaluation
- **Innovation**: Web research with source citations prevents AI hallucination
- **Privacy**: No user data stored; all processing in-memory or client-side
- **User Testing**: Designed for 3-minute end-to-end flow validation

The project abstracts real evaluation rubrics and business plan structures without exposing sensitive institutional documents. All schemas are generalized and de-identified.

## Team

Contributors (alphabetical):
- dev_meerkat
- Junha
- Project4070
- Simmers
- SuhyunLim
- yellowcowCDR

## License

This project was created for the GDG AFKathon 2026 hackathon. The code uses various open-source libraries. See individual dependencies for their licenses.

## Acknowledgments

- **Google Developer Groups** for organizing AFKathon 2026
- **Google Gemini** for providing the AI capabilities
- Inspired by real experiences navigating Korean government startup funding programs
- Built with ❤️ using AI coding agents in a Ralphthon format
