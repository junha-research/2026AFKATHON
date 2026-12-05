package com.afkathon.psst.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String serviceName = "PSST 사업계획서 AI 코파일럿";
    private String serviceVersion = "0.1.0-mvp";
    private Cors cors = new Cors();
    private Ai ai = new Ai();
    private Schemas schemas = new Schemas();
    private Storage storage = new Storage();

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public String getServiceVersion() {
        return serviceVersion;
    }

    public void setServiceVersion(String serviceVersion) {
        this.serviceVersion = serviceVersion;
    }

    public Cors getCors() {
        return cors;
    }

    public void setCors(Cors cors) {
        this.cors = cors;
    }

    public Ai getAi() {
        return ai;
    }

    public void setAi(Ai ai) {
        this.ai = ai;
    }

    public Schemas getSchemas() {
        return schemas;
    }

    public void setSchemas(Schemas schemas) {
        this.schemas = schemas;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }

    public static class Cors {
        private String allowedOrigins = "https://fe-one-dusky.vercel.app,https://*.vercel.app,http://localhost:5173,http://127.0.0.1:5173";

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class Ai {
        private String mode = "auto";
        private String serverUrl = "";
        private int serverConnectTimeoutMs = 3000;
        private int serverReadTimeoutMs = 28000;
        private Gemini gemini = new Gemini();

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public String getServerUrl() {
            return serverUrl;
        }

        public void setServerUrl(String serverUrl) {
            this.serverUrl = serverUrl;
        }

        public int getServerConnectTimeoutMs() {
            return serverConnectTimeoutMs;
        }

        public void setServerConnectTimeoutMs(int serverConnectTimeoutMs) {
            this.serverConnectTimeoutMs = serverConnectTimeoutMs;
        }

        public int getServerReadTimeoutMs() {
            return serverReadTimeoutMs;
        }

        public void setServerReadTimeoutMs(int serverReadTimeoutMs) {
            this.serverReadTimeoutMs = serverReadTimeoutMs;
        }

        public boolean hasServerUrl() {
            return serverUrl != null && !serverUrl.isBlank();
        }

        public Gemini getGemini() {
            return gemini;
        }

        public void setGemini(Gemini gemini) {
            this.gemini = gemini;
        }
    }

    public static class Gemini {
        private String apiKey = "";
        private String baseUrl = "https://generativelanguage.googleapis.com";
        private String model = "gemini-2.5-flash";
        private String researchModel = "gemini-2.5-flash";
        private String evaluationModel = "gemini-2.5-flash";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 25000;
        private double generationTemperature = 0.4;
        private double evaluationTemperature = 0.1;
        private int maxRetries = 1;

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public String getResearchModel() {
            return researchModel;
        }

        public void setResearchModel(String researchModel) {
            this.researchModel = researchModel;
        }

        public String getEvaluationModel() {
            return evaluationModel;
        }

        public void setEvaluationModel(String evaluationModel) {
            this.evaluationModel = evaluationModel;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public double getGenerationTemperature() {
            return generationTemperature;
        }

        public void setGenerationTemperature(double generationTemperature) {
            this.generationTemperature = generationTemperature;
        }

        public double getEvaluationTemperature() {
            return evaluationTemperature;
        }

        public void setEvaluationTemperature(double evaluationTemperature) {
            this.evaluationTemperature = evaluationTemperature;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public boolean hasApiKey() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    public static class Schemas {
        private String slotSchemaPath = "";
        private String rubricSchemaPath = "";
        private String sampleIdeasPath = "";

        public String getSlotSchemaPath() {
            return slotSchemaPath;
        }

        public void setSlotSchemaPath(String slotSchemaPath) {
            this.slotSchemaPath = slotSchemaPath;
        }

        public String getRubricSchemaPath() {
            return rubricSchemaPath;
        }

        public void setRubricSchemaPath(String rubricSchemaPath) {
            this.rubricSchemaPath = rubricSchemaPath;
        }

        public String getSampleIdeasPath() {
            return sampleIdeasPath;
        }

        public void setSampleIdeasPath(String sampleIdeasPath) {
            this.sampleIdeasPath = sampleIdeasPath;
        }
    }

    public static class Storage {
        private String exportDir = "./storage/exports";
        private boolean saveExportsLocally = true;
        private boolean allowPublicListing = false;

        public String getExportDir() {
            return exportDir;
        }

        public void setExportDir(String exportDir) {
            this.exportDir = exportDir;
        }

        public boolean isSaveExportsLocally() {
            return saveExportsLocally;
        }

        public void setSaveExportsLocally(boolean saveExportsLocally) {
            this.saveExportsLocally = saveExportsLocally;
        }

        public boolean isAllowPublicListing() {
            return allowPublicListing;
        }

        public void setAllowPublicListing(boolean allowPublicListing) {
            this.allowPublicListing = allowPublicListing;
        }
    }
}
