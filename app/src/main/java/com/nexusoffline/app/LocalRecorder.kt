package com.nexusoffline.app
import android.media.AudioRecord
import android.media.AudioFormat
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Private PCM recording; no remote recognizer and no persistent audio files. */
object WaveAudio {
    const val RATE=16000
    fun encode(pcm:ByteArray):ByteArray{
        require(pcm.size%2==0)
        val header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36+pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE*2).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size)
        return header.array()+pcm
    }
}
class LocalRecorder {
    @Volatile private var stop=false
    fun stop(){stop=true}
    @android.annotation.SuppressLint("MissingPermission")
    fun record(onReady:()->Unit):ByteArray{
        val min=AudioRecord.getMinBufferSize(WaveAudio.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        require(min>0)
        val r=AudioRecord(MediaRecorder.AudioSource.MIC,WaveAudio.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(min,3200)*2)
        require(r.state==AudioRecord.STATE_INITIALIZED)
        val data=ByteArrayOutputStream();val b=ByteArray(maxOf(min,3200));stop=false
        try{r.startRecording();onReady();while(!stop&&data.size()<WaveAudio.RATE*2*15){val n=r.read(b,0,b.size);if(n<=0)break;data.write(b,0,n-(n%2))}}
        finally{runCatching{r.stop()};r.release()}
        require(data.size()>=WaveAudio.RATE/2)
        return WaveAudio.encode(data.toByteArray())
    }
}
