export async function readPdfText(getDocument,bytes,assets={}){
 const task=getDocument({data:new Uint8Array(bytes),isEvalSupported:false,disableFontFace:true,useSystemFonts:false,enableXfa:false,stopAtErrors:true,...assets});
 try{
  const doc=await task.promise;if(doc.numPages>250)throw Error('PDF exceeds 250 pages. Split it into smaller documents.');
  const pages=[];let length=0;
  for(let i=1;i<=doc.numPages;i++){const page=await doc.getPage(i);const text=(await page.getTextContent()).items.map(x=>x.str??'').join(' ').trim();page.cleanup();if(text){length+=text.length;if(length>2_000_000)throw Error('Extracted PDF text exceeds 2 MB.');pages.push('# Page '+i+'\n'+text);}}
  if(!pages.length)throw Error('No extractable text. Scanned/image PDFs require OCR, which is not included.');
  return pages.join('\n\n');
 }finally{await task.destroy();}
}
