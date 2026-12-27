package com.bykyo.sparknote

import org.junit.Assert.*
import org.junit.Test

class StudioTest {
    @Test fun softwareMp3() {
        val stream=java.io.ByteArrayOutputStream()
        val encoder=Mp3Sink(stream,48000)
        val pcm=ByteArray(96000)
        encoder.write(pcm,pcm.size)
        encoder.finish(48000)
        val result=stream.toByteArray()
        assertTrue(result.size in 15500..18500)
        assertEquals(255,result[0].toInt() and 255)
    }
    @Test fun lassoBoundary() {
        val tri=listOf(Dot(0f,0f),Dot(80f,0f),Dot(0f,80f))
        assertTrue(insideLasso(Dot(5f,12f),tri))
        assertFalse(insideLasso(Dot(60f,60f),tri))
    }
    @Test fun inkRoundTrip() {
        val line=Stroke(listOf(Dot(4f,9f,.64f),Dot(17f,12f,1.5f)),2,2.5f)
        val restored=Stroke.decode(line.uid,line.encode())
        assertEquals(line.points,restored.points)
        assertEquals(2,restored.tone)
        assertEquals(line.uid,restored.uid)
    }
    @Test fun eraserHitsBetweenSamples() {
        val line=Stroke(listOf(Dot(0f,0f),Dot(100f,100f)),0,2f)
        assertTrue(line.touches(50f,51f,2f))
        assertFalse(line.touches(50f,62f,2f))
    }
    @Test fun multipleAudioClips() {
        val tag=formatAudioMarkerTag(3723000,1,3)
        val row=parseAudioMarkers("$tag deneme",3).single()
        assertEquals(3723000L,row.positionMs)
        assertEquals(1,row.audioIndex)
        assertEquals("deneme",row.text)
        assertTrue(parseAudioMarkers("[11:75] metin",1).isEmpty())
    }
    @Test fun markdownTags() {
        assertEquals(listOf("çalışma","ders/1"),extractTags("#çalışma #ders/1 #çalışma"))
        assertEquals("&lt;b&gt;&amp;",escapeHtml("<b>&"))
    }
}