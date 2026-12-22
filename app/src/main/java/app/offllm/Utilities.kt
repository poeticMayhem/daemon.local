package app.offllm
internal object OfflineUtilities {
    fun calculate(input: String): String {
        require(input.length<=256) {"Expression too long."}
        val s=input.replace(Regex("\\s+"),"")
        val p=Parser(s)
        val v=p.expr()
        require(p.end() && v.isFinite()){"Invalid arithmetic expression."}
        return if(v==0.0) "0" else if(v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
    }
    private class Parser(val s:String){
        var i=0
        fun end()=i==s.length
        fun eat(c:Char):Boolean {if(s.getOrNull(i)==c){i++;return true};return false}
        fun expr():Double {var a=term();while(true){if(eat('+'))a+=term() else if(eat('-'))a-=term() else return a}}
        fun term():Double {var a=factor();while(true){if(eat('*'))a*=factor() else if(eat('/')){val b=factor();require(b!=0.0){"Division by zero."};a/=b}else if(eat('%')){val b=factor();require(b!=0.0){"Division by zero."};a%=b}else return a}}
        fun factor():Double {if(eat('+'))return factor();if(eat('-'))return -factor();if(eat('(')){val a=expr();require(eat(')')){"Missing closing parenthesis."};return a}
            val m=Regex("^(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?").find(s.substring(i))?:error("Expected a number."); i+=m.value.length;return m.value.toDouble()}
    }
    fun formatJson(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("{") -> org.json.JSONObject(trimmed).toString(2)
            trimmed.startsWith("[") -> org.json.JSONArray(trimmed).toString(2)
            else -> throw IllegalArgumentException("Input must be a JSON object or array.")
        }
    }
    fun stats(s:String) = "Characters: ${s.codePointCount(0,s.length)}\nWords: ${Regex("\\S+").findAll(s).count()}\nLines: ${if(s.isEmpty())0 else s.split(Regex("\\r\\n|\\n|\\r")).size}\nUTF-8 bytes: ${s.toByteArray().size}"
}
