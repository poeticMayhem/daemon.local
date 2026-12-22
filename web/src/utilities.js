// Deterministic utilities: no model, eval, shell or network.
export function calculate(input){if(input.length>256)throw Error('Expression too long.');const s=input.replace(/\s/g,'');let i=0;
 const token=()=>s[i];function eat(t){if(s.startsWith(t,i)){i+=t.length;return true;}return false;}
 function expr(){let a=term();while(true){if(eat('+'))a+=term();else if(eat('-'))a-=term();else return a;}}
 function term(){let a=factor();while(true){if(eat('*'))a*=factor();else if(eat('/')){const b=factor();if(b===0)throw Error('Division by zero.');a/=b;}else if(eat('%')){const b=factor();if(b===0)throw Error('Division by zero.');a%=b;}else return a;}}
 function factor(){if(eat('+'))return factor();if(eat('-'))return -factor();if(eat('(')){const v=expr();if(!eat(')'))throw Error('Missing closing parenthesis.');return v;}const m=s.slice(i).match(/^(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?/);if(!m)throw Error('Expected a number.');i+=m[0].length;return Number(m[0]);}
 const value=expr();if(i!==s.length||!Number.isFinite(value)||token())throw Error('Invalid arithmetic expression.');return String(Object.is(value,-0)?0:value);}
export function transform(kind,text){switch(kind){case 'calc':return calculate(text);case 'json':return JSON.stringify(JSON.parse(text),null,2);case 'stats':return JSON.stringify({characters:[...text].length,words:(text.trim().match(/\S+/gu)||[]).length,lines:text?text.split(/\r\n|\n|\r/).length:0,utf8Bytes:new TextEncoder().encode(text).length},null,2);default:throw Error('Unknown utility');}}
