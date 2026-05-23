#!/usr/bin/env python3
"""
음성 파일에서 텍스트를 추출하는 프로그램
OpenAI Whisper API + pyannote.audio를 사용하여 화자 구분 포함
"""

import os
import sys
import argparse
from pathlib import Path
import traceback
from openai import OpenAI
from pyannote.audio import Pipeline
import torch
import tempfile
from pydub import AudioSegment


# 지원되는 오디오 파일 확장자
SUPPORTED_FORMATS = {'.mp3', '.wav', '.m4a', '.ogg', '.flac', '.aac', '.wma', '.mp4'}

# OpenAI API 파일 크기 제한 (바이트)
MAX_FILE_SIZE = 25 * 1024 * 1024  # 25MB

# 분할 단위 (밀리초) - 10분
CHUNK_DURATION_MS = 10 * 60 * 1000  # 10 minutes


def check_api_key():
    """OpenAI API 키 확인"""
    api_key = os.getenv('OPENAI_API_KEY')
    if not api_key:
        print("\n[ERROR] 오류: OPENAI_API_KEY 환경변수가 설정되지 않았습니다.")
        print("\n설정 방법:")
        print("  Windows (PowerShell):")
        print("    $env:OPENAI_API_KEY='your-api-key-here'")
        print("\n  Windows (cmd):")
        print("    set OPENAI_API_KEY=your-api-key-here")
        print("\n  Linux/Mac:")
        print("    export OPENAI_API_KEY='your-api-key-here'")
        print("\nAPI 키는 https://platform.openai.com/api-keys 에서 발급받을 수 있습니다.")
        sys.exit(1)
    return api_key


def check_hf_token():
    """Hugging Face 토큰 확인 (pyannote 사용)"""
    hf_token = os.getenv('HF_TOKEN')
    if not hf_token:
        print("\n[WARNING]  경고: HF_TOKEN 환경변수가 설정되지 않았습니다.")
        print("화자 구분 기능을 사용하려면 Hugging Face 토큰이 필요합니다.")
        print("\n설정 방법:")
        print("1. https://huggingface.co/settings/tokens 에서 토큰 생성")
        print("2. https://huggingface.co/pyannote/speaker-diarization 모델 accept")
        print("3. 환경변수 설정:")
        print("   Windows (PowerShell): $env:HF_TOKEN='your-hf-token-here'")
        print("   Windows (cmd): set HF_TOKEN=your-hf-token-here")
        print("   Linux/Mac: export HF_TOKEN='your-hf-token-here'")
        print("\n화자 구분 없이 계속하려면 --no-diarization 옵션을 사용하세요.")
        return None
    return hf_token


def get_audio_files(directory):
    """디렉토리에서 지원되는 오디오 파일 목록 가져오기"""
    audio_files = []
    directory_path = Path(directory).resolve()

    if not directory_path.exists():
        print(f"오류: 디렉토리를 찾을 수 없습니다: {directory}")
        return []

    if not directory_path.is_dir():
        print(f"오류: 올바른 디렉토리가 아닙니다: {directory}")
        return []

    for file_path in directory_path.iterdir():
        if file_path.is_file() and file_path.suffix.lower() in SUPPORTED_FORMATS:
            audio_files.append(file_path.resolve())

    return sorted(audio_files)


def split_audio_file(file_path, chunk_duration_ms=CHUNK_DURATION_MS):
    """큰 오디오 파일을 작은 청크로 분할"""
    try:
        print(f"  파일이 너무 큽니다. 분할 중...")

        # pydub로 오디오 파일 로드
        audio = AudioSegment.from_file(str(file_path))

        # 청크로 분할
        chunks = []
        total_duration = len(audio)

        for i, start_ms in enumerate(range(0, total_duration, chunk_duration_ms)):
            end_ms = min(start_ms + chunk_duration_ms, total_duration)
            chunk = audio[start_ms:end_ms]

            # 임시 파일로 저장
            temp_file = tempfile.NamedTemporaryFile(
                suffix=file_path.suffix,
                delete=False
            )
            chunk.export(temp_file.name, format=file_path.suffix[1:])

            chunks.append({
                'file': temp_file.name,
                'start_time': start_ms / 1000.0,  # 초 단위
                'end_time': end_ms / 1000.0,
                'duration': (end_ms - start_ms) / 1000.0
            })

        print(f"  [OK] {len(chunks)}개의 청크로 분할 완료")
        return chunks

    except Exception as e:
        print(f"  파일 분할 오류: {str(e)}")
        return None


def cleanup_chunks(chunks):
    """임시 청크 파일들 정리"""
    if not chunks:
        return

    for chunk in chunks:
        try:
            if os.path.exists(chunk['file']):
                os.unlink(chunk['file'])
        except Exception as e:
            print(f"  임시 파일 삭제 오류: {str(e)}")


def transcribe_with_whisper_api(file_path, client, language=None):
    """OpenAI Whisper API로 음성을 텍스트로 변환"""
    try:
        with open(file_path, 'rb') as audio_file:
            # Whisper API 호출 (타임스탬프 포함)
            if language:
                transcript = client.audio.transcriptions.create(
                    model="whisper-1",
                    file=audio_file,
                    language=language,
                    response_format="verbose_json",
                    timestamp_granularities=["segment"]
                )
            else:
                transcript = client.audio.transcriptions.create(
                    model="whisper-1",
                    file=audio_file,
                    response_format="verbose_json",
                    timestamp_granularities=["segment"]
                )

        return transcript

    except Exception as e:
        print(f"  Whisper API 오류: {str(e)}")
        return None


def diarize_audio(file_path, pipeline):
    """pyannote.audio로 화자 구분"""
    try:
        import soundfile as sf
        import torch

        # soundfile로 오디오 파일 읽기
        waveform, sample_rate = sf.read(str(file_path))

        # 모노 채널로 변환 (필요시)
        if len(waveform.shape) > 1:
            waveform = waveform.mean(axis=1)

        # torch tensor로 변환
        waveform_tensor = torch.from_numpy(waveform).float()

        # pyannote 형식으로 변환
        audio_dict = {
            'waveform': waveform_tensor.unsqueeze(0),
            'sample_rate': sample_rate
        }

        # 화자 구분 실행
        diarization_output = pipeline(audio_dict)

        # pyannote 4.0의 DiarizeOutput에서 speaker_diarization 추출
        diarization = diarization_output.speaker_diarization

        # 결과를 리스트로 변환
        speaker_segments = []
        for turn, _, label in diarization.itertracks(yield_label=True):
            speaker_segments.append({
                'start': turn.start,
                'end': turn.end,
                'speaker': label
            })

        return speaker_segments

    except Exception as e:
        print(f"  화자 구분 오류: {str(e)}")
        return None


def merge_transcription_and_diarization(transcript, speaker_segments):
    """Whisper 결과와 화자 구분 결과를 병합"""
    merged_results = []

    # transcript의 각 세그먼트에 대해 화자 매칭
    for segment in transcript.segments:
        # TranscriptionSegment 객체의 속성 접근
        segment_start = segment.start
        segment_end = segment.end
        segment_text = segment.text.strip()

        # 해당 시간대의 주요 화자 찾기
        speaker = find_speaker_for_segment(segment_start, segment_end, speaker_segments)

        merged_results.append({
            'start': segment_start,
            'end': segment_end,
            'speaker': speaker,
            'text': segment_text
        })

    return merged_results


def find_speaker_for_segment(start, end, speaker_segments):
    """특정 시간 구간의 주요 화자 찾기"""
    if not speaker_segments:
        return "Speaker 1"

    # 겹치는 시간이 가장 많은 화자 찾기
    speaker_durations = {}
    segment_duration = end - start

    for seg in speaker_segments:
        # 겹치는 구간 계산
        overlap_start = max(start, seg['start'])
        overlap_end = min(end, seg['end'])

        if overlap_start < overlap_end:
            overlap_duration = overlap_end - overlap_start
            speaker = seg['speaker']

            if speaker not in speaker_durations:
                speaker_durations[speaker] = 0
            speaker_durations[speaker] += overlap_duration

    if speaker_durations:
        # 가장 많이 겹치는 화자 반환
        return max(speaker_durations, key=speaker_durations.get)

    return "Speaker 1"


def format_transcript(merged_results):
    """화자별로 텍스트 포맷팅"""
    formatted_text = []
    current_speaker = None
    current_text = []

    for result in merged_results:
        speaker = result['speaker']
        text = result['text']

        if speaker != current_speaker:
            # 이전 화자의 텍스트 저장
            if current_speaker is not None and current_text:
                formatted_text.append(f"[{current_speaker}] {' '.join(current_text)}")

            # 새 화자 시작
            current_speaker = speaker
            current_text = [text]
        else:
            # 같은 화자 계속
            current_text.append(text)

    # 마지막 화자 저장
    if current_speaker is not None and current_text:
        formatted_text.append(f"[{current_speaker}] {' '.join(current_text)}")

    return '\n\n'.join(formatted_text)


def transcribe_audio(file_path, client, output_dir, language=None, enable_diarization=True, diarization_pipeline=None):
    """오디오 파일을 텍스트로 변환 (화자 구분 포함, 대용량 파일 자동 분할)"""
    chunks = None
    try:
        print(f"\n처리 중: {file_path.name}")

        # 파일 존재 확인
        if not file_path.exists():
            print(f"  오류: 파일이 존재하지 않습니다!")
            return False

        # 파일 크기 확인
        file_size = file_path.stat().st_size
        file_size_mb = file_size / (1024 * 1024)
        print(f"  파일 크기: {file_size_mb:.1f}MB")

        # 파일이 너무 크면 분할
        needs_splitting = file_size > MAX_FILE_SIZE

        if needs_splitting:
            chunks = split_audio_file(file_path)
            if not chunks:
                print(f"  오류: 파일 분할 실패!")
                return False

            # 각 청크 처리
            all_transcripts = []
            for i, chunk in enumerate(chunks, 1):
                print(f"  청크 {i}/{len(chunks)} 처리 중...")
                chunk_path = Path(chunk['file'])
                transcript = transcribe_with_whisper_api(chunk_path, client, language)

                if transcript:
                    all_transcripts.append({
                        'transcript': transcript,
                        'start_time': chunk['start_time'],
                        'end_time': chunk['end_time']
                    })
                else:
                    print(f"  경고: 청크 {i} 처리 실패")

            if not all_transcripts:
                return False

            # 청크 결과 병합
            print(f"  [OK] 언어: {all_transcripts[0]['transcript'].language}")
            combined_text = "\n\n".join([t['transcript'].text.strip() for t in all_transcripts])

            # 화자 구분은 분할된 파일에서 지원 안 함 (전체 파일 필요)
            if enable_diarization:
                print("  2/3: 화자 구분 건너뜀 (분할된 파일은 화자 구분 미지원)")

            formatted_text = combined_text

        else:
            # 1단계: Whisper API로 음성 인식
            print("  1/3: Whisper API로 음성 인식 중...")
            transcript = transcribe_with_whisper_api(file_path, client, language)

            if not transcript:
                return False

            print(f"  [OK] 언어: {transcript.language}")

            # 2단계: 화자 구분 (옵션)
            speaker_segments = None
            if enable_diarization and diarization_pipeline:
                print("  2/3: 화자 구분 중...")
                speaker_segments = diarize_audio(file_path, diarization_pipeline)

                if speaker_segments:
                    unique_speakers = set(seg['speaker'] for seg in speaker_segments)
                    print(f"  [OK] 감지된 화자 수: {len(unique_speakers)}")
            else:
                print("  2/3: 화자 구분 건너뜀")

            # 결과 포맷팅
            if speaker_segments:
                # 화자 구분 결과와 병합
                merged_results = merge_transcription_and_diarization(transcript, speaker_segments)
                formatted_text = format_transcript(merged_results)
            else:
                # 화자 구분 없이 일반 텍스트
                formatted_text = transcript.text.strip()

        # 3단계: 결과 저장
        print("  3/3: 결과 저장 중...")

        output_filename = f"{file_path.stem}_transcript.txt"
        output_path = Path(output_dir) / output_filename

        # 텍스트 저장
        with open(output_path, 'w', encoding='utf-8') as f:
            f.write(formatted_text)

        print(f"[OK] 완료: {output_filename}")

        return True

    except Exception as e:
        print(f"[ERROR] 오류: {file_path.name}")
        print(f"  {str(e)}")
        traceback.print_exc()
        return False

    finally:
        # 임시 청크 파일 정리
        if chunks:
            cleanup_chunks(chunks)


def main():
    parser = argparse.ArgumentParser(
        description='디렉토리의 음성 파일들에서 텍스트를 추출합니다 (화자 구분 포함).',
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
사용 예시:
  python audio_to_text.py ./audio_files
  python audio_to_text.py ./audio_files -o ./transcripts
  python audio_to_text.py ./audio_files -l ko
  python audio_to_text.py ./audio_files --no-diarization

지원 형식: mp3, wav, m4a, ogg, flac, aac, wma, mp4

필수 환경변수:
  OPENAI_API_KEY: OpenAI API 키
  HF_TOKEN: Hugging Face 토큰 (화자 구분 사용 시)
        """
    )

    parser.add_argument(
        'input_dir',
        help='음성 파일이 있는 디렉토리 경로'
    )

    parser.add_argument(
        '-o', '--output-dir',
        default=None,
        help='텍스트 파일을 저장할 디렉토리 (기본값: 입력 디렉토리와 동일)'
    )

    parser.add_argument(
        '-l', '--language',
        default=None,
        help='음성 언어 코드 (예: ko, en, ja). 지정하지 않으면 자동 감지.'
    )

    parser.add_argument(
        '--no-diarization',
        action='store_true',
        help='화자 구분 기능 비활성화'
    )

    args = parser.parse_args()

    # API 키 확인
    api_key = check_api_key()

    # OpenAI 클라이언트 초기화
    client = OpenAI(api_key=api_key)

    # 화자 구분 파이프라인 초기화
    diarization_pipeline = None
    enable_diarization = not args.no_diarization

    if enable_diarization:
        hf_token = check_hf_token()
        if hf_token:
            try:
                print("\n화자 구분 모델 로딩 중...")
                device = "cuda" if torch.cuda.is_available() else "cpu"
                diarization_pipeline = Pipeline.from_pretrained(
                    "pyannote/speaker-diarization-3.1",
                    token=hf_token
                )
                diarization_pipeline.to(torch.device(device))
                print(f"[OK] 화자 구분 모델 로딩 완료 (디바이스: {device})")
            except Exception as e:
                print(f"[WARNING]  화자 구분 모델 로딩 실패: {str(e)}")
                print("화자 구분 없이 계속 진행합니다.")
                enable_diarization = False
        else:
            enable_diarization = False

    # 출력 디렉토리 설정
    output_dir = args.output_dir if args.output_dir else args.input_dir
    output_path = Path(output_dir)
    output_path.mkdir(parents=True, exist_ok=True)

    # 오디오 파일 목록 가져오기
    print(f"\n디렉토리 검색 중: {args.input_dir}")
    audio_files = get_audio_files(args.input_dir)

    if not audio_files:
        print(f"\n지원되는 오디오 파일을 찾을 수 없습니다.")
        print(f"지원 형식: {', '.join(sorted(SUPPORTED_FORMATS))}")
        return

    print(f"\n총 {len(audio_files)}개의 오디오 파일을 찾았습니다.")

    # 각 파일 처리
    success_count = 0
    for i, audio_file in enumerate(audio_files, 1):
        print(f"\n[{i}/{len(audio_files)}]", end=" ")
        if transcribe_audio(
            audio_file,
            client,
            output_dir,
            args.language,
            enable_diarization,
            diarization_pipeline
        ):
            success_count += 1

    # 결과 요약
    print(f"\n{'='*50}")
    print(f"처리 완료: {success_count}/{len(audio_files)}개 성공")
    print(f"출력 디렉토리: {output_path.absolute()}")


if __name__ == "__main__":
    main()
