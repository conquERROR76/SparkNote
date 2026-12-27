package com.bykyo.sparknote

import de.sciss.jump3r.mp3.*
import de.sciss.jump3r.mpg.MPGLib
import java.io.OutputStream

// Direct PCM path avoids the desktop javax.sound wrappers.
internal class Mp3Sink(private val out: OutputStream, sampleRate: Int):PcmSink {
    private val lame=Lame()
    private val flags:LameGlobalFlags
    private val encoded=ByteArray(32768)
    private val samples=IntArray(4096)
    private var closed=false
    init {
        val gain=GainAnalysis()
        val bits=BitStream()
        val presets=Presets()
        val pvt=QuantizePVT()
        val quant=Quantize()
        val tag=VBRTag()
        val version=Version()
        val id3=ID3Tag()
        val mpg=MPGLib()
        val reservoir=Reservoir()
        val tables=Takehiro()
        lame.setModules(gain,bits,presets,pvt,quant,tag,version,id3,mpg)
        bits.setModules(gain,mpg,version,tag)
        presets.setModules(lame)
        pvt.setModules(tables,reservoir,PsyModel())
        quant.setModules(bits,reservoir,pvt,tables)
        tag.setModules(lame,bits,version)
        id3.setModules(bits,version)
        reservoir.setModules(bits)
        tables.setModules(pvt)
        flags=lame.lame_init().apply {
            num_channels=1
            mode=MPEGMode.MONO
            in_samplerate=sampleRate
            out_samplerate=sampleRate
            brate=128
            quality=5
            bWriteVbrTag=false
        }
        id3.id3tag_init(flags)
        check(lame.lame_init_params(flags)>=0)
    }
    override fun write(pcm:ByteArray,length:Int) {
        var pos=0
        while(pos+1<length) {
            val count=minOf(samples.size,(length-pos)/2)
            for(i in 0 until count) {
                samples[i]=((pcm[pos].toInt() and 255) shl 16) or (pcm[pos+1].toInt() shl 24)
                pos+=2
            }
            val n=lame.lame_encode_buffer_int(flags,samples,samples,count,encoded,0,encoded.size)
            check(n>=0)
            out.write(encoded,0,n)
        }
    }
    override fun finish(totalSamples:Long) {
        try {
            val n=lame.lame_encode_flush(flags,encoded,0,encoded.size)
            check(n>=0)
            out.write(encoded,0,n)
        } finally {abort()}
    }
    override fun abort() {
        if(!closed) {
            closed=true
            lame.lame_close(flags)
            out.close()
        }
    }
}