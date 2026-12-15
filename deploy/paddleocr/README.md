# PaddleOCR / PP-StructureV3 serving

当前后端调用 `POST /layout-parsing`，默认地址 `http://127.0.0.1:8080`。

## 启动（GPU）

前置：

- Python 3.10.12
- `paddlepaddle-gpu==3.2.0`（cu126 源）
- `paddlex==3.8.0` / `paddleocr==3.8.0`
- NVIDIA 驱动 ≥ 550；1650 Ti 4GB 实测可用，显存峰值约 3.7GB

```bat
deploy\paddleocr\start-v3-gpu.cmd
```

服务起来后：

```bash
curl http://127.0.0.1:8080/health
curl http://127.0.0.1:8080/openapi.json
```

## 基准（GTX 1650 Ti 4GB）

`aqs.pdf` 9 页：

- CPU：约 978 秒
- GPU：约 345 秒（2.8 倍）
- 输出：9 页、569 个文本块、3 个表格、2 个公式

表格页仍是主要耗时（单页约 68 秒），但整体已在 6 分钟内。

## 注意

- 1650 Ti 只有 4GB 显存，峰值接近上限；跑大文件前关闭 QQ、浏览器硬件加速、游戏等占显存程序
- 如果出现 CUDA OOM，降级表格/公式模型或关闭 `useRegionDetection`
- `ocr_fast.yaml` 是纯 OCR 管线的 CPU 配置，V3 用 `pp_structure_v3_fast.yaml`
