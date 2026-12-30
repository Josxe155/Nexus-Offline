package com.nexusoffline.app
import org.junit.Assert.*
import org.junit.Test
class DataTests {
 @Test fun updateVersion(){assertTrue(Updates.newer("0.2.0","0.1.9"));assertTrue(Updates.newer("1.0","0.9.9"));assertFalse(Updates.newer("1.0.0","1.0"));assertFalse(Updates.newer("0.9","1.0"));assertFalse(Updates.newer("invalid","1.0"))}
 @Test fun mergeLatest(){val a=Chat(id="a",title="old",updatedAt=10);val b=a.copy(title="new",updatedAt=20);assertEquals("new",mergeChats(listOf(a),listOf(b)).single().title);assertEquals("new",mergeChats(listOf(b),listOf(a)).single().title)}
 @Test fun tombstones(){val a=Chat(id="a",updatedAt=10);val b=a.copy(deleted=true);assertTrue(mergeChats(listOf(a),listOf(b)).single().deleted);assertFalse(mergeChats(listOf(a),listOf(a.copy(updatedAt=9,deleted=true))).single().deleted)}
 @Test fun independentChats(){val a=Chat(id="a",updatedAt=1);val b=Chat(id="b",updatedAt=2);assertEquals(listOf("b","a"),mergeChats(listOf(a),listOf(b)).map{it.id})}
 @Test fun modelPinned(){assertEquals(64,ModelCatalog.SHA.length);assertEquals(343490560L,ModelCatalog.SIZE);assertTrue(ModelCatalog.SOURCE.contains("8d42ab5f1db14cad987fac57aeb17d070f9e180d"))}
 @Test fun defaults(){assertEquals("openrouter/free",Provider.OPENROUTER.model);assertEquals("openai/gpt-oss-20b",Provider.GROQ.model);assertEquals("",Provider.LOCAL.model)}
}
