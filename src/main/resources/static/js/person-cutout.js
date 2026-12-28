/*
 * Who stands in a photograph, cut out on the phone (28/12, Luca: «la persona davanti al numero»). A worker of its own, so that
 * the page does not stop while it counts: it is given the pixels and answers with how much of a person there is in each.
 *
 * The network is MediaPipe's selfie segmentation (Google, Apache 2.0), taken to plain numbers by tools/person_cutout_model.py.
 * Its steps are written out here because its own runtime is WebAssembly, which our Content-Security-Policy refuses, and weighs
 * twenty-five times as much. Nothing leaves the phone.
 */
(function () {
  "use strict";

  var SIDE = 256;
  /** The mask is made on a copy of the photograph this long, and follows its light within this many pixels. */
  var FINE = 720;
  var REACH = 3;
  var SMOOTH = 0.01;

  /** A number of 16 bits as JavaScript has it: old phones have no Float16Array. */
  function half(bits) {
    var sign = bits & 0x8000 ? -1 : 1;
    var power = (bits >> 10) & 31;
    var rest = bits & 1023;
    return power === 0 ? sign * rest * Math.pow(2, -24) : sign * (1 + rest / 1024) * Math.pow(2, power - 15);
  }

  /** The file: how long the list of the steps is, the list, and the weights they point to. */
  function read(buffer) {
    var length = new DataView(buffer).getUint32(0, true);
    var text = "";
    var letters = new Uint8Array(buffer, 4, length);
    for (var i = 0; i < length; i++) {
      text += String.fromCharCode(letters[i]);
    }
    var net = JSON.parse(text);
    var packed = new Uint16Array(buffer.slice(4 + length));
    var weights = {};
    Object.keys(net.weights).forEach(function (id) {
      var place = net.weights[id];
      var values = new Float32Array(place[1]);
      for (var n = 0; n < values.length; n++) {
        values[n] = half(packed[place[0] + n]);
      }
      weights[id] = { values: values, shape: place[2] };
    });
    return { steps: net.steps, input: net.input, output: net.output, weights: weights };
  }

  function padding(size, kernel, stride) {
    return Math.max(0, (Math.ceil(size / stride) - 1) * stride + kernel - size) >> 1;
  }

  /** The convolution of one point, most of the network: kept apart because it is five times faster without the kernel's loops. */
  function pointwise(a, points, deep, kernel, bias, out) {
    for (var p = 0, from = 0, to = 0; p < points; p++, from += deep) {
      for (var c = 0, k = 0; c < bias.length; c++, to++) {
        var sum = bias[c];
        for (var j = 0; j < deep; j++, k++) {
          sum += a[from + j] * kernel[k];
        }
        out[to] = sum;
      }
    }
    return out;
  }

  /** Where a kernel of this size touches the picture, one call for each of its points that is inside. */
  function slide(height, width, kh, kw, stride, touch) {
    var down = Math.ceil(height / stride);
    var across = Math.ceil(width / stride);
    var top = padding(height, kh, stride);
    var left = padding(width, kw, stride);
    for (var y = 0; y < down; y++) {
      for (var x = 0; x < across; x++) {
        for (var ky = 0; ky < kh; ky++) {
          var sy = y * stride + ky - top;
          for (var kx = 0; kx < kw; kx++) {
            var sx = x * stride + kx - left;
            if (sy >= 0 && sy < height && sx >= 0 && sx < width) {
              touch(y * across + x, sy * width + sx, ky * kw + kx);
            }
          }
        }
      }
    }
  }

  function filled(size, bias) {
    var out = new Float32Array(size);
    for (var i = 0; i < size; i++) {
      out[i] = bias[i % bias.length];
    }
    return out;
  }

  function convolution(a, kernel, bias, stride, size) {
    var deep = a.shape[3];
    var kh = kernel.shape[1];
    var kw = kernel.shape[2];
    var n = bias.values.length;
    if (kh * kw === 1) {
      return pointwise(a.values, a.shape[1] * a.shape[2], deep, kernel.values, bias.values, new Float32Array(size));
    }
    var out = filled(size, bias.values);
    slide(a.shape[1], a.shape[2], kh, kw, stride, function (to, from, k) {
      for (var c = 0; c < n; c++) {
        var at = (c * kh * kw + k) * deep;
        for (var j = 0; j < deep; j++) {
          out[to * n + c] += a.values[from * deep + j] * kernel.values[at + j];
        }
      }
    });
    return out;
  }

  function depthwise(a, kernel, bias, stride, size) {
    var n = a.shape[3];
    var out = filled(size, bias.values);
    slide(a.shape[1], a.shape[2], kernel.shape[1], kernel.shape[2], stride, function (to, from, k) {
      for (var c = 0; c < n; c++) {
        out[to * n + c] += a.values[from * n + c] * kernel.values[k * n + c];
      }
    });
    return out;
  }

  /** The last step but one: every point becomes four. */
  function unfold(a, kernel, bias, size) {
    var width = a.shape[2];
    var deep = a.shape[3];
    var out = new Float32Array(size);
    for (var p = 0; p < a.shape[1] * width; p++) {
      for (var k = 0; k < 4; k++) {
        var sum = bias.values[0];
        for (var j = 0; j < deep; j++) {
          sum += a.values[p * deep + j] * kernel.values[k * deep + j];
        }
        out[(Math.floor(p / width) * 2 + (k >> 1)) * width * 2 + (p % width) * 2 + (k & 1)] = sum;
      }
    }
    return out;
  }

  /** A picture of any depth in another size, each point from the four around it. */
  function resized(a, height, width, deep, down, across) {
    var out = new Float32Array(down * across * deep);
    for (var y = 0; y < down; y++) {
      var fy = Math.min(height - 1, Math.max(0, (y + 0.5) * height / down - 0.5));
      var y0 = Math.floor(fy);
      var y1 = Math.min(height - 1, y0 + 1);
      for (var x = 0; x < across; x++) {
        var fx = Math.min(width - 1, Math.max(0, (x + 0.5) * width / across - 0.5));
        var x0 = Math.floor(fx);
        var x1 = Math.min(width - 1, x0 + 1);
        for (var c = 0; c < deep; c++) {
          var over = a[(y0 * width + x0) * deep + c] * (1 - fx + x0) + a[(y0 * width + x1) * deep + c] * (fx - x0);
          var under = a[(y1 * width + x0) * deep + c] * (1 - fx + x0) + a[(y1 * width + x1) * deep + c] * (fx - x0);
          out[(y * across + x) * deep + c] = over * (1 - fy + y0) + under * (fy - y0);
        }
      }
    }
    return out;
  }

  function average(a) {
    var n = a.shape[3];
    var out = new Float32Array(n);
    var points = a.values.length / n;
    for (var i = 0; i < a.values.length; i++) {
      out[i % n] += a.values[i] / points;
    }
    return out;
  }

  /** One of the two may be a single row of factors, one for each channel. */
  function times(a, b) {
    var large = a.values.length < b.values.length ? b.values : a.values;
    var small = a.values.length < b.values.length ? a.values : b.values;
    return large.map(function (value, i) { return value * small[i % small.length]; });
  }

  var STEPS = {
    conv: function (a, kernel, bias, stride, size) { return convolution(a, kernel, bias, stride, size); },
    depthwise: function (a, kernel, bias, stride, size) { return depthwise(a, kernel, bias, stride, size); },
    unfold: function (a, kernel, bias, stride, size) { return unfold(a, kernel, bias, size); },
    average: function (a) { return average(a); },
    twice: function (a) { return resized(a.values, a.shape[1], a.shape[2], a.shape[3], a.shape[1] * 2, a.shape[2] * 2); },
    add: function (a, b) { return a.values.map(function (value, i) { return value + b.values[i]; }); },
    times: function (a, b) { return times(a, b); },
    relu: function (a) { return a.values.map(function (value) { return value > 0 ? value : 0; }); },
    swish: function (a) { return a.values.map(function (value) { return value * Math.min(6, Math.max(0, value + 3)) / 6; }); },
    logistic: function (a) { return a.values.map(function (value) { return 1 / (1 + Math.exp(-value)); }); }
  };

  /** How much of a person there is in each point of a picture 256 by 256, its colours from 0 to 1. */
  function run(net, picture) {
    var known = Object.assign({}, net.weights);
    known[net.input] = { values: picture, shape: [1, SIDE, SIDE, 3] };
    net.steps.forEach(function (step) {
      var from = step[1].map(function (id) { return known[id]; });
      var size = step[3].reduce(function (all, n) { return all * n; }, 1);
      known[step[2]] = { values: STEPS[step[0]](from[0], from[1], from[2], step[4], size), shape: step[3] };
    });
    return known[net.output].values;
  }

  /** The mean around each point, whatever the reach: two passes with a running sum. */
  function blurred(a, height, width, reach) {
    function pass(from, lines, length, line, step) {
      var out = new Float32Array(from.length);
      for (var l = 0; l < lines; l++) {
        var sum = 0;
        var n = 0;
        for (var i = -reach; i < length; i++) {
          if (i + reach < length) {
            sum += from[l * line + (i + reach) * step];
            n++;
          }
          if (i - reach - 1 >= 0) {
            sum -= from[l * line + (i - reach - 1) * step];
            n--;
          }
          if (i >= 0) {
            out[l * line + i * step] = sum / n;
          }
        }
      }
      return out;
    }
    return pass(pass(a, height, width, width, 1), width, height, 1, width);
  }

  /**
   * The soft mask drawn to the edges of the photograph (a guided filter, He 2010): the network sees one point for every four
   * or seven of the picture, and its edge alone is a halo around the hair.
   */
  function sharpened(mask, light, height, width) {
    function mean(a) { return blurred(a, height, width, REACH); }
    function product(a, b) { return a.map(function (value, i) { return value * b[i]; }); }
    var lightMean = mean(light);
    var maskMean = mean(mask);
    var both = mean(product(light, mask));
    var square = mean(product(light, light));
    var slope = both.map(function (value, i) {
      return (value - lightMean[i] * maskMean[i]) / (square[i] - lightMean[i] * lightMean[i] + SMOOTH);
    });
    var base = maskMean.map(function (value, i) { return value - slope[i] * lightMean[i]; });
    var slopes = mean(slope);
    var bases = mean(base);
    return light.map(function (value, i) {
      var sure = Math.min(1, Math.max(0, (slopes[i] * value + bases[i] - 0.45) / 0.45));
      return sure * sure * (3 - 2 * sure);
    });
  }

  /** The part of the picture the person is in, with some air, or null when there is nobody. */
  function whereabouts(mask, height, width) {
    var box = { left: width, top: height, right: 0, bottom: 0 };
    var count = 0;
    mask.forEach(function (sure, i) {
      if (sure > 0.5) {
        var x = i % width;
        var y = Math.floor(i / width);
        box = { left: Math.min(box.left, x), top: Math.min(box.top, y), right: Math.max(box.right, x + 1), bottom: Math.max(box.bottom, y + 1) };
        count++;
      }
    });
    if (count < mask.length * 0.02) {
      return null;
    }
    var air = 0.12 * Math.max(box.right - box.left, box.bottom - box.top);
    return {
      left: Math.max(0, Math.floor(box.left - air)), top: Math.max(0, Math.floor(box.top - air)),
      right: Math.min(width, Math.ceil(box.right + air)), bottom: Math.min(height, Math.ceil(box.bottom + air))
    };
  }

  /** A part of the picture as the network wants it. */
  function seen(colours, width, box) {
    var w = box.right - box.left;
    var h = box.bottom - box.top;
    var part = new Float32Array(w * h * 3);
    for (var y = 0; y < h; y++) {
      part.set(colours.subarray(((y + box.top) * width + box.left) * 3, ((y + box.top) * width + box.right) * 3), y * w * 3);
    }
    return resized(part, h, w, 3, SIDE, SIDE);
  }

  /**
   * The person of a photograph, from 0 to 255 a point; null when there is nobody. Looked at twice: whole, and then only where
   * they are, or who stands far away has an edge made of steps.
   */
  function cutout(net, rgba, height, width) {
    var colours = new Float32Array(height * width * 3);
    var light = new Float32Array(height * width);
    for (var i = 0; i < light.length; i++) {
      for (var c = 0; c < 3; c++) {
        colours[i * 3 + c] = rgba[i * 4 + c] / 255;
      }
      light[i] = 0.299 * colours[i * 3] + 0.587 * colours[i * 3 + 1] + 0.114 * colours[i * 3 + 2];
    }
    var whole = { left: 0, top: 0, right: width, bottom: height };
    var mask = resized(run(net, seen(colours, width, whole)), SIDE, SIDE, 1, height, width);
    var box = whereabouts(mask, height, width);
    if (!box) {
      return null;
    }
    var w = box.right - box.left;
    var h = box.bottom - box.top;
    if (w * h < 0.8 * width * height) {
      var close = resized(run(net, seen(colours, width, box)), SIDE, SIDE, 1, h, w);
      mask.fill(0);
      for (var y = 0; y < h; y++) {
        mask.set(close.subarray(y * w, (y + 1) * w), (y + box.top) * width + box.left);
      }
    }
    return Uint8ClampedArray.from(sharpened(mask, light, height, width), function (sure) { return sure * 255; });
  }

  if (typeof module === "object" && module.exports) {
    module.exports = { half: half, read: read, run: run, cutout: cutout, blurred: blurred, resized: resized, whereabouts: whereabouts, FINE: FINE, SIDE: SIDE };
    return;
  }

  /** Asked once, with the address of the network and the pixels: answers with the mask, or null when there is nobody. */
  self.addEventListener("message", function (event) {
    var asked = event.data;
    fetch(asked.network).then(function (answer) {
      if (!answer.ok) {
        throw new Error("no network");
      }
      return answer.arrayBuffer();
    }).then(function (buffer) {
      return cutout(read(buffer), asked.pixels, asked.height, asked.width);
    }).catch(function () { return null; }).then(function (mask) { self.postMessage(mask); });
  });
})();
