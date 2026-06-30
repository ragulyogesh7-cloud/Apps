package com.example.service

import android.content.Context
import com.example.data.SettingsManager
import java.io.File
import java.util.Properties
import javax.activation.DataHandler
import javax.activation.FileDataSource
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

object EmailSender {

    fun sendEmailWithAttachment(
        context: Context,
        settings: SettingsManager,
        subject: String,
        body: String,
        attachmentFile: File
    ): Result<Unit> {
        return try {
            val host = settings.smtpHost
            val port = settings.smtpPort
            val user = settings.smtpUser
            val pass = settings.smtpPass
            val from = settings.senderEmail.ifEmpty { user }
            val to = settings.senderEmail.ifEmpty { settings.receiverEmail.ifEmpty { user } }

            if (user.isEmpty() || pass.isEmpty()) {
                return Result.failure(Exception("SMTP credentials are not configured"))
            }

            val props = Properties().apply {
                put("mail.smtp.host", host)
                put("mail.smtp.port", port)
                if (port == "465") {
                    put("mail.smtp.socketFactory.port", port)
                    put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory")
                    put("mail.smtp.socketFactory.fallback", "false")
                } else if (port == "587") {
                    put("mail.smtp.starttls.enable", "true")
                }
                put("mail.smtp.auth", "true")
                // Increase timeouts to prevent hanging on slow network connections
                put("mail.smtp.connectiontimeout", "15000")
                put("mail.smtp.timeout", "15000")
            }

            val session = Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(user, pass)
                }
            })

            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(from))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
                setSubject(subject)

                val multipart = MimeMultipart()

                // Text body part
                val textBodyPart = MimeBodyPart().apply {
                    setText(body)
                }
                multipart.addBodyPart(textBodyPart)

                // Attachment body part
                if (attachmentFile.exists()) {
                    val attachmentBodyPart = MimeBodyPart().apply {
                        val source = FileDataSource(attachmentFile)
                        dataHandler = DataHandler(source)
                        fileName = attachmentFile.name
                    }
                    multipart.addBodyPart(attachmentBodyPart)
                }

                setContent(multipart)
            }

            Transport.send(message)
            Result.success(Unit)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }
}
