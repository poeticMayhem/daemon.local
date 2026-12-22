import {test} from 'node:test';import assert from 'node:assert/strict';import {sampleShark} from '../src/shark.js';
test('native-inspired shark point field is stable and bounded',()=>{const a=sampleShark();assert.equal(a.length,1280);assert.deepEqual(a,sampleShark());assert.ok(a.every(([u,v,w])=>u>=-1&&u<=1.34&&Math.abs(v)<=.75&&w>=.42&&w<=1.28));});
