package com.nexusoffline.app

import org.junit.Assert.*
import org.junit.Test

class DownloadPolicyTest {
    @Test fun validatesResumeRangeExactly(){
        assertTrue(DownloadPolicy.rangeMatches("bytes 50-99/100",50,100))
        assertTrue(DownloadPolicy.rangeMatches("bytes 50-59/100",50,100))
        assertFalse(DownloadPolicy.rangeMatches("bytes 49-99/100",50,100))
        assertFalse(DownloadPolicy.rangeMatches("bytes 50-99/101",50,100))
        assertFalse(DownloadPolicy.rangeMatches("bytes 50-100/100",50,100))
        assertFalse(DownloadPolicy.rangeMatches("bytes 50-49/100",50,100))
        assertFalse(DownloadPolicy.rangeMatches("bytes 50-99/*",50,100))
        assertFalse(DownloadPolicy.rangeMatches(null,50,100))
    }

    @Test fun handlesLargeFileProgress(){
        val total=2_481_831_936L
        assertEquals(0,DownloadPolicy.percent(0,total))
        assertEquals(50,DownloadPolicy.percent(total/2,total))
        assertEquals(100,DownloadPolicy.percent(total,total))
        assertEquals(100,DownloadPolicy.percent(total+50,total))
        assertEquals(0,DownloadPolicy.percent(-50,total))
        assertEquals(0,DownloadPolicy.percent(100,0))
    }
}
