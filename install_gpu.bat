@echo off
echo GPU 가속을 위한 PyTorch CUDA 버전 설치 중...
echo.

pip uninstall -y torch torchvision torchaudio
pip install torch torchvision torchaudio --index-url https://download.pytorch.org/whl/cu121
pip install -r requirements.txt

echo.
echo 설치 완료!
echo CUDA가 제대로 설치되었는지 확인합니다...
python -c "import torch; print(f'\nCUDA 사용 가능: {torch.cuda.is_available()}'); print(f'GPU: {torch.cuda.get_device_name(0) if torch.cuda.is_available() else \"N/A\"}')"

pause
