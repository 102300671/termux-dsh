(function () {
  'use strict';
  if (typeof Promise.withResolvers !== 'function') {
    Promise.withResolvers = function () {
      var resolve, reject;
      var promise = new Promise(function (res, rej) { resolve = res; reject = rej; });
      return { promise: promise, resolve: resolve, reject: reject };
    };
  }
  if (typeof AbortSignal !== 'undefined' && typeof AbortSignal.any !== 'function') {
    AbortSignal.any = function (signals) {
      var controller = new AbortController();
      var list = Array.prototype.slice.call(signals);
      function watch(signal) {
        if (signal.aborted) { controller.abort(signal.reason); return; }
        signal.addEventListener('abort', function () { controller.abort(signal.reason); }, { once: true });
      }
      for (var i = 0; i < list.length; i++) watch(list[i]);
      return controller.signal;
    };
  }
  if (typeof Array.prototype.toSorted !== 'function') {
    Array.prototype.toSorted = function (compareFn) { return this.slice().sort(compareFn); };
  }
  if (typeof Array.prototype.toReversed !== 'function') {
    Array.prototype.toReversed = function () { return this.slice().reverse(); };
  }
  if (typeof Array.prototype.with !== 'function') {
    Array.prototype.with = function (index, value) {
      var copy = this.slice();
      var i = index < 0 ? copy.length + index : index;
      copy[i] = value;
      return copy;
    };
  }
  if (typeof Object.groupBy !== 'function') {
    Object.groupBy = function (items, callback) {
      var result = Object.create(null);
      var index = 0;
      items.forEach(function (item) {
        var key = callback(item, index++);
        if (!Object.prototype.hasOwnProperty.call(result, key)) result[key] = [];
        result[key].push(item);
      });
      return result;
    };
  }
  if (typeof Map.groupBy !== 'function') {
    Map.groupBy = function (items, callback) {
      var result = new Map();
      var index = 0;
      items.forEach(function (item) {
        var key = callback(item, index++);
        var list = result.get(key);
        if (!list) { list = []; result.set(key, list); }
        list.push(item);
      });
      return result;
    };
  }
  if (typeof Promise.try !== 'function') {
    Promise.try = function (fn) {
      return new Promise(function (resolve) { resolve(fn()); });
    };
  }
  if (typeof URL.parse !== 'function') {
    URL.parse = function (url, base) {
      try { return new URL(url, base); } catch (e) { return null; }
    };
  }
  if (typeof RegExp.escape !== 'function') {
    RegExp.escape = function (str) {
      return String(str).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    };
  }
  if (typeof Set.prototype.union !== 'function') {
    Set.prototype.union = function (other) {
      var out = new Set(this);
      var self = this;
      if (other && typeof other.forEach === 'function') other.forEach(function (v) { out.add(v); });
      return out;
    };
    Set.prototype.intersection = function (other) {
      var out = new Set();
      this.forEach(function (v) { if (other.has(v)) out.add(v); });
      return out;
    };
  }
})();
