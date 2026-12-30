package com.nexusoffline.app
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
class DataTests {
 @Test fun updateVersion(){assertTrue(Updates.newer("5.0","0.3.0"));assertTrue(Updates.newer("5.1","5.0"));assertTrue(Updates.newer("6.1","5.5"));assertTrue(Updates.newer("0.3.0","0.2.0"));assertFalse(Updates.newer("0.2","0.3"));assertFalse(Updates.newer("invalid","1.0"))}
 @Test fun mergeLatest(){val a=Chat(id="a",title="old",updatedAt=10);val b=a.copy(title="new",updatedAt=20);assertEquals("new",mergeChats(listOf(a),listOf(b)).single().title)}
 @Test fun tombstones(){val a=Chat(id="a",updatedAt=10);assertTrue(mergeChats(listOf(a),listOf(a.copy(deleted=true))).single().deleted)}
 @Test fun uniqueModel(){assertEquals(2481831936L,ModelCatalog.SIZE);assertEquals(64,ModelCatalog.SHA.length);assertTrue(ModelCatalog.SOURCE.contains("c6a1202a829ddd234650c1adaebfa7215c935c8b"));assertEquals("gemma-4-E2B-it.litertlm",ModelCatalog.NAME)}
 @Test fun memoryGuard(){assertTrue(DeviceCapacity(6000000000L,2400000000L,false,true).ready);assertTrue(DeviceCapacity(3500000000L,1700000000L,false,true).ready);assertEquals(1024,DeviceCapacity(3500000000L,1700000000L,false,true).contextTokens);assertFalse(DeviceCapacity(2600000000L,2000000000L,false,true).supported);assertFalse(DeviceCapacity(8000000000L,1000000000L,false,true).ready);assertFalse(DeviceCapacity(8000000000L,3000000000L,true,true).ready);assertFalse(DeviceCapacity(8000000000L,3000000000L,false,false).ready)}
 @Test fun waveHeader(){val pcm=ByteArray(32000);val wav=WaveAudio.encode(pcm);assertEquals(32044,wav.size);assertEquals("RIFF",String(wav,0,4));assertEquals("WAVE",String(wav,8,4));assertEquals("data",String(wav,36,4));assertEquals(16000,ByteBuffer.wrap(wav,24,4).order(ByteOrder.LITTLE_ENDIAN).int);assertEquals(32000,ByteBuffer.wrap(wav,40,4).order(ByteOrder.LITTLE_ENDIAN).int)}
 @Test fun waveRejectsUnaligned(){assertThrows(IllegalArgumentException::class.java){WaveAudio.encode(ByteArray(3))}}
}
