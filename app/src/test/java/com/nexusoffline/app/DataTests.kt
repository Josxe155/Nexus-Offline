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

 @Test fun routeOnlineOrdered(){assertEquals(listOf(Provider.GEMINI,Provider.GROQ,Provider.OPENROUTER,Provider.LOCAL),IntelligenceRouter.plan(true,true,setOf(Provider.OPENROUTER,Provider.GEMINI,Provider.GROQ),true))}
 @Test fun routeWithoutConsent(){assertEquals(listOf(Provider.LOCAL),IntelligenceRouter.plan(true,false,setOf(Provider.GEMINI),true))}
 @Test fun routeWithoutInternet(){assertEquals(listOf(Provider.LOCAL),IntelligenceRouter.plan(false,true,setOf(Provider.GROQ),true))}
 @Test fun noFalseReady(){assertFalse(IntelligenceRouter.ready(false,true,setOf(Provider.GROQ),false));assertFalse(IntelligenceRouter.ready(true,false,setOf(Provider.GEMINI),false))}
 @Test fun cloudOnly(){assertEquals(listOf(Provider.GROQ),IntelligenceRouter.plan(true,true,setOf(Provider.GROQ),false))}
 @Test fun expandedModelPinned(){assertEquals(977184032L,ModelCatalog.expanded.size);assertEquals(64,ModelCatalog.expanded.sha.length);assertTrue(ModelCatalog.expanded.source.contains("3e71fdc616e563401dead2e0992fbf39c79390f6"))}
 @Test fun chooseModels(){val both=setOf("compact","expanded");assertEquals(ModelCatalog.expanded,ModelCatalog.best(DeviceCapacity(6000000000L,3000000000L,false,true),both));assertEquals(ModelCatalog.compact,ModelCatalog.best(DeviceCapacity(4000000000L,2000000000L,false,true),both));assertNull(ModelCatalog.best(DeviceCapacity(6000000000L,5000000000L,true,true),both));assertNull(ModelCatalog.best(DeviceCapacity(6000000000L,5000000000L,false,false),both))}
}
