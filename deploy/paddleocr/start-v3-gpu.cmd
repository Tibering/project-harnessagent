@echo off
rem PP-StructureV3 GPU serving（GTX 1650 Ti 4GB 验证配置）
rem 前置：已安装 paddlepaddle-gpu==3.2.0（cu126）与 paddlex/paddleocr 3.8.0
rem 显存峰值约 3.7GB；跑大文件前先关掉占显存的程序。
setlocal
set PADDLE_PDX_CPU_NUM_THREADS=12
"D:\DevSoftWare\mise\data\installs\python\3.10.12\python.exe" -m paddlex ^
  --pipeline "%~dp0pp_structure_v3_fast.yaml" ^
  --serve --host 127.0.0.1 --port 8080 --device gpu:0
endlocal
