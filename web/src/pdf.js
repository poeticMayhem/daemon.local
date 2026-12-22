import {getDocument,GlobalWorkerOptions} from 'pdfjs-dist/legacy/build/pdf.mjs';
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.mjs?url';
import {readPdfText} from './pdf-core.js';
GlobalWorkerOptions.workerSrc=workerUrl;
export const extractPdf=bytes=>readPdfText(getDocument,bytes,{standardFontDataUrl:new URL("./pdf-res/standard_fonts/",location.href).href,cMapUrl:new URL("./pdf-res/cmaps/",location.href).href,cMapPacked:true});
