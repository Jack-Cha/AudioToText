# AudioToText - 음성 파일 텍스트 변환

음성 파일을 텍스트로 변환하는 프로그램입니다. Python (OpenAI Whisper API)과 Java (Naver Clova Note API) 두 가지 버전을 제공합니다.

## 주요 특징

- **고성능 음성 인식**: OpenAI Whisper API 사용으로 높은 정확도
- **화자 구분**: pyannote.audio를 통한 자동 화자 구분
- **대용량 파일 지원**: 25MB 이상 파일 자동 분할 처리
- **다국어 지원**: 한국어, 영어, 일본어 등 다양한 언어 지원
- **다양한 포맷**: mp3, wav, m4a, ogg, flac, aac, wma, mp4 지원

## 기존 버전 대비 개선사항

### 이전 (로컬 Whisper)
- 낮은 인식률 (특히 한국어)
- 화자 구분 불가
- 느린 처리 속도
- 높은 메모리 사용량

### 개선 후 (Whisper API + 화자 구분)
- **높은 인식률**: 최신 Whisper 모델 사용
- **화자 구분**: 자동으로 여러 화자 식별
- **빠른 처리**: 클라우드 기반 처리
- **낮은 비용**: $0.006/분 ($0.36/시간)

## 설치 방법

### 1. 필수 요구사항
- Python 3.8 이상
- OpenAI API 키
- Hugging Face 토큰 (화자 구분 사용 시)

### 2. 패키지 설치

```bash
pip install -r requirements.txt
```

### 3. PyTorch 설치 (GPU 사용 시)

```bash
# CUDA 지원 (GPU 가속)
pip install torch torchvision torchaudio --index-url https://download.pytorch.org/whl/cu121

# CPU만 사용하는 경우
pip install torch torchvision torchaudio
```

## API 키 설정

### OpenAI API 키

1. https://platform.openai.com/api-keys 에서 API 키 발급
2. 환경변수 설정:

**Windows (PowerShell):**
```powershell
$env:OPENAI_API_KEY='sk-your-api-key-here'
```

**Windows (cmd):**
```cmd
set OPENAI_API_KEY=sk-your-api-key-here
```

**Linux/Mac:**
```bash
export OPENAI_API_KEY='sk-your-api-key-here'
```

### Hugging Face 토큰 (화자 구분 사용 시)

1. https://huggingface.co/settings/tokens 에서 토큰 생성
2. https://huggingface.co/pyannote/speaker-diarization 페이지에서 모델 라이센스 accept
3. 환경변수 설정:

**Windows (PowerShell):**
```powershell
$env:HF_TOKEN='hf_your-token-here'
```

**Windows (cmd):**
```cmd
set HF_TOKEN=hf_your-token-here
```

**Linux/Mac:**
```bash
export HF_TOKEN='hf_your-token-here'
```

## 사용 방법

### 기본 사용 (화자 구분 포함)

```bash
python audio_to_text.py ./audio_files
```

### 출력 디렉토리 지정

```bash
python audio_to_text.py ./audio_files -o ./transcripts
```

### 언어 지정 (인식 속도 향상)

```bash
# 한국어
python audio_to_text.py ./audio_files -l ko

# 영어
python audio_to_text.py ./audio_files -l en

# 일본어
python audio_to_text.py ./audio_files -l ja
```

### 화자 구분 없이 사용

```bash
python audio_to_text.py ./audio_files --no-diarization
```

## 출력 형식

### 화자 구분 활성화 시

```
[SPEAKER_00] 안녕하세요, 오늘 회의를 시작하겠습니다.

[SPEAKER_01] 네, 반갑습니다. 오늘 안건이 무엇인가요?

[SPEAKER_00] 오늘은 새로운 프로젝트에 대해 논의하려고 합니다.

[SPEAKER_01] 좋습니다. 자세히 설명해주세요.
```

### 화자 구분 비활성화 시

```
안녕하세요, 오늘 회의를 시작하겠습니다. 네, 반갑습니다. 오늘 안건이 무엇인가요? 오늘은 새로운 프로젝트에 대해 논의하려고 합니다. 좋습니다. 자세히 설명해주세요.
```

## 대용량 파일 처리

### 자동 파일 분할
- **파일 크기 제한**: OpenAI API는 25MB 제한
- **자동 분할**: 25MB 이상 파일은 자동으로 10분 단위로 분할
- **자동 병합**: 분할된 결과를 자동으로 하나의 파일로 병합
- **임시 파일 관리**: 처리 후 자동으로 임시 파일 삭제

### 처리 과정
1. 파일 크기 확인
2. 필요시 자동 분할 (10분 단위)
3. 각 청크를 순차적으로 Whisper API로 처리
4. 결과를 하나의 텍스트 파일로 병합
5. 임시 파일 자동 정리

**참고**: 분할된 파일은 화자 구분이 지원되지 않습니다. 화자 구분이 필요한 경우 25MB 이하 파일을 사용하세요.

## 비용 정보

### OpenAI Whisper API
- **가격**: $0.006/분
- **예시**:
  - 10분 음성: $0.06
  - 1시간 음성: $0.36
  - 10시간 음성: $3.60

### Hugging Face (pyannote.audio)
- **무료** (로컬 실행)
- GPU 사용 시 처리 속도 향상

## 성능 비교

| 항목 | 기존 (로컬 Whisper base) | 개선 후 (Whisper API) |
|------|-------------------------|---------------------|
| 한국어 인식률 | ★★☆☆☆ | ★★★★★ |
| 처리 속도 | 느림 | 빠름 |
| 화자 구분 | ❌ | ✅ |
| GPU 필요 | 선택적 | 불필요 (API) |
| 비용 | 무료 | $0.006/분 |

## 문제 해결

### OpenAI API 오류

**문제**: `openai.error.AuthenticationError`
**해결**: OPENAI_API_KEY 환경변수가 올바르게 설정되었는지 확인

### Hugging Face 토큰 오류

**문제**: `pyannote.audio` 모델 로딩 실패
**해결**:
1. HF_TOKEN 환경변수 확인
2. https://huggingface.co/pyannote/speaker-diarization 모델 라이센스 accept 확인

### 메모리 부족

**문제**: 화자 구분 시 메모리 부족
**해결**: `--no-diarization` 옵션으로 화자 구분 비활성화

### 파일 크기 제한

**문제**: OpenAI API는 25MB 제한
**해결**: 큰 파일은 사전에 분할 필요 (향후 자동 분할 기능 추가 예정)

## 지원되는 파일 형식

- MP3 (.mp3)
- WAV (.wav)
- M4A (.m4a)
- OGG (.ogg)
- FLAC (.flac)
- AAC (.aac)
- WMA (.wma)
- MP4 (.mp4)

## 라이센스

이 프로젝트는 개인 사용 목적으로 제작되었습니다.

---

## Java 프로젝트 (Naver Clova Note API)

### 개요

Naver Clova Note API를 사용하는 Java 클라이언트입니다. Python 버전과 별도로 사용할 수 있습니다.

### 특징

- **Naver Clova Note API**: 한국어 최적화된 음성 인식
- **화자 구분**: 자동 화자 구분 기능 지원
- **Maven 기반**: 의존성 관리 및 빌드 자동화
- **간단한 사용법**: 명령줄에서 바로 실행 가능

### 설치 및 빌드

#### 1. 사전 요구사항
- Java 11 이상
- Maven 3.6 이상
- Naver Cloud Platform 계정 및 Clova Speech API 키

#### 2. API 키 발급

1. [Naver Cloud Platform Console](https://console.ncloud.com/ai-application-service/clova-speech) 로그인
2. 도메인 생성 (단문 인식 또는 장문 인식 선택)
   - **단문 인식**: 일반적인 음성 파일용 (권장)
   - **장문 인식**: 긴 음성 파일 또는 비동기 처리용
3. 생성된 도메인 선택 후 "설정" 탭에서 다음 정보 확인:
   - **Secret Key** (인증 키)
   - **Invoke URL** (호출 URL) - REST API 엔드포인트
   - gRPC URL (실시간 스트리밍용, 현재 미사용)

#### 3. 설정 파일 생성

```bash
# 템플릿 복사
cp config.properties.template config.properties

# config.properties 파일 편집
# clova.secret.key와 clova.invoke.url 입력
```

**config.properties 예시:**
```properties
clova.secret.key=YOUR_SECRET_KEY_HERE
clova.invoke.url=https://clovaspeech-gw.ncloud.com/external/v1/1234/xxxxx
clova.language=Kor
output.directory=Text
```

**주의**:
- **Secret Key**: 도메인 설정의 "인증 키" (단일 키 값)
- **Invoke URL**: 도메인 설정의 "호출 URL" (각 도메인마다 고유한 URL)
- **gRPC URL**: 실시간 스트리밍 전용 (이 클라이언트는 REST API 사용하므로 불필요)
- 기존 CSR API의 Client ID/Secret 방식과 다릅니다

#### 4. 프로젝트 빌드

```bash
# 의존성 다운로드 및 빌드
mvn clean package

# 실행 가능한 JAR 파일이 target/ 디렉토리에 생성됩니다
```

### 사용 방법

#### 기본 사용법

```bash
# JAR 파일로 실행
java -jar target/clova-note-client-1.0.0.jar Audio/sample.mp3

# Maven으로 직접 실행
mvn exec:java -Dexec.mainClass="com.audiototext.clovanote.ClovaNoteApp" -Dexec.args="Audio/sample.mp3"
```

#### 지원되는 파일 형식
- MP3 (.mp3)
- WAV (.wav)
- M4A (.m4a)
- FLAC (.flac)
- OGG (.ogg)

#### 출력 결과

변환된 텍스트는 `Text/` 디렉토리에 저장됩니다:
```
Text/sample_transcript.txt
```

### 프로젝트 구조

```
AudioToText/
├── src/
│   ├── main/
│   │   ├── java/com/audiototext/clovanote/
│   │   │   ├── ClovaNoteClient.java      # API 클라이언트
│   │   │   └── ClovaNoteApp.java         # 메인 애플리케이션
│   │   └── resources/
│   │       └── logback.xml               # 로깅 설정
│   └── test/
│       └── java/
├── pom.xml                               # Maven 설정
├── config.properties.template            # 설정 템플릿
└── config.properties                     # 실제 설정 (git 제외)
```

### API 사용 예제

```java
import com.audiototext.clovanote.ClovaNoteClient;

// 클라이언트 생성
ClovaNoteClient client = new ClovaNoteClient(
    "YOUR_SECRET_KEY",
    "https://clovaspeech-gw.ncloud.com/external/v1/1234/xxxxx"
);

// 파일 변환 (동기 방식)
String result = client.transcribeAudioFile(audioFile, "Kor");

// 텍스트 추출
String text = client.extractText(result);
```

### 비용 정보

Naver Clova Speech API 요금제는 [공식 문서](https://www.ncloud.com/product/aiService/clovaSpeech)를 참조하세요.

### 문제 해결

#### API 인증 오류
```
Error: Authentication Failed: HTTP 401
```
**해결**:
- `config.properties`의 `clova.secret.key`가 올바른지 확인하세요
- `clova.invoke.url`이 올바른지 확인하세요
- CLOVA Speech 콘솔의 도메인 설정에서 두 값을 다시 확인하세요

#### 파일을 찾을 수 없음
```
Error: Audio file not found
```
**해결**: 파일 경로가 올바른지 확인하세요. 상대 경로 또는 절대 경로를 사용할 수 있습니다.

#### 메모리 부족
```
java.lang.OutOfMemoryError
```
**해결**: JVM 힙 크기를 늘려서 실행하세요:
```bash
java -Xmx2g -jar target/clova-note-client-1.0.0.jar Audio/sample.mp3
```

---

## 참고 링크

### Python 프로젝트
- [OpenAI Whisper API](https://platform.openai.com/docs/guides/speech-to-text)
- [pyannote.audio](https://github.com/pyannote/pyannote-audio)
- [Hugging Face](https://huggingface.co/)

### Java 프로젝트
- [Naver Clova Speech](https://www.ncloud.com/product/aiService/clovaSpeech)
- [Clova Speech API Documentation](https://api.ncloud-docs.com/docs/ai-application-service-clovanote)
