"""Porta la rete che ritaglia le persone (MediaPipe selfie segmentation, Google, Apache 2.0) nel file che legge
static/js/person-cutout.js: l'elenco dei passi in JSON e i pesi a 16 bit, cosi' come sono nell'originale.

    npm pack @mediapipe/selfie_segmentation && tar xzf mediapipe-selfie_segmentation-*.tgz
    pip install tflite flatbuffers numpy
    python3 tools/person_cutout_model.py package/selfie_segmentation.tflite \
        src/main/resources/static/js/person-network.bin

Si rifa' solo se cambia la rete. Sta in /js perche' li' l'indirizzo porta l'impronta del contenuto.
"""
import json, struct, sys

import numpy as np
import tflite

NAMES = {"CONV_2D": "conv", "DEPTHWISE_CONV_2D": "depthwise", "CUSTOM": "unfold", "AVERAGE_POOL_2D": "average",
         "RESIZE_BILINEAR": "twice", "ADD": "add", "MUL": "times", "RELU": "relu", "HARD_SWISH": "swish", "LOGISTIC": "logistic"}


def main(source, target):
    model = tflite.Model.GetRootAsModel(open(source, "rb").read(), 0)
    graph = model.Subgraphs(0)
    codes = {v: k for k, v in vars(tflite.BuiltinOperator).items() if isinstance(v, int)}
    shape = lambda i: [int(n) for n in graph.Tensors(i).ShapeAsNumpy()] if graph.Tensors(i).ShapeLength() else []
    alias, weights, blobs, steps = {}, {}, [], []

    def used(i):
        i = alias.get(i, i)
        data = model.Buffers(graph.Tensors(i).Buffer())
        if data.DataLength() and i not in weights:
            assert graph.Tensors(i).Type() == tflite.TensorType.FLOAT16
            values = np.frombuffer(data.DataAsNumpy().tobytes(), "<f2")
            weights[i] = [sum(len(b) for b in blobs), len(values), shape(i)]
            blobs.append(values)
        return i

    for n in range(graph.OperatorsLength()):
        op = graph.Operators(n)
        code = model.OperatorCodes(op.OpcodeIndex())
        name = codes[max(code.BuiltinCode(), code.DeprecatedBuiltinCode())]
        inputs, output = [int(i) for i in op.InputsAsNumpy()], int(op.OutputsAsNumpy()[0])
        if name == "DEQUANTIZE":
            alias[output] = inputs[0]
            continue
        stride = 1
        if name in ("CONV_2D", "DEPTHWISE_CONV_2D"):
            options = tflite.Conv2DOptions() if name == "CONV_2D" else tflite.DepthwiseConv2DOptions()
            options.Init(op.BuiltinOptions().Bytes, op.BuiltinOptions().Pos)
            assert options.FusedActivationFunction() == 0 and options.DilationHFactor() == 1
            stride = options.StrideH()
        if name == "RESIZE_BILINEAR":
            inputs = inputs[:1]
        steps.append([NAMES[name], [used(i) for i in inputs], output, shape(output), stride])

    text = json.dumps({"steps": steps, "weights": weights, "input": int(graph.InputsAsNumpy()[0]),
                       "output": int(graph.OutputsAsNumpy()[0])}, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(target, "wb") as out:
        out.write(struct.pack("<I", len(text)) + text + np.concatenate(blobs).astype("<f2").tobytes())


if __name__ == "__main__":
    main(*sys.argv[1:3])
