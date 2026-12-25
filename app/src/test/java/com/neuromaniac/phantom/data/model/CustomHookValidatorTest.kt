package com.neuromaniac.phantom.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomHookValidatorTest {

    @Test
    fun acceptsBlankAndValidRules() {
        assertTrue(CustomHookValidator.validate("").isValid)
        assertTrue(CustomHookValidator.validate("   ").isValid)

        val valid = """
            [
              {
                "packageName": "com.example.app",
                "className": "android.os.Build",
                "member": "MODEL",
                "type": "field",
                "value": "Pixel 10 Pro",
                "enabled": true
              },
              {
                "packageName": "com.example.app",
                "className": "com.example.app.DeviceInfo",
                "member": "getName",
                "type": "method",
                "argTypes": "int, String",
                "value": "custom",
                "enabled": true
              }
            ]
        """.trimIndent()
        assertTrue(CustomHookValidator.validate(valid).isValid)
        assertEquals(2, CustomHookValidator.parseValidatedArray(valid).length())
    }

    @Test
    fun allowsDisabledDocumentationEntry() {
        val docOnly = """[{"_section": "notes", "_note": "Example", "enabled": false}]"""
        assertTrue(CustomHookValidator.validate(docOnly).isValid)
    }

    @Test
    fun requiresAllowGlobalWhenPackageNameOmitted() {
        val globalNoFlag = """
            [{"className": "android.os.Build", "member": "BRAND", "type": "field", "value": "Google", "enabled": true}]
        """.trimIndent()
        assertFalse(CustomHookValidator.validate(globalNoFlag).isValid)

        val globalConfirmed = """
            [{"className": "android.os.Build", "member": "BRAND", "type": "field", "value": "Google", "enabled": true, "allowGlobal": true}]
        """.trimIndent()
        assertTrue(CustomHookValidator.validate(globalConfirmed).isValid)
    }

    @Test
    fun rejectsInvalidJsonInvalidTargetsAndDuplicates() {
        assertFalse(CustomHookValidator.validate("{bad}").isValid)
        assertEquals(0, CustomHookValidator.parseValidatedArray("{bad}").length())

        val badArg = """
            [{
              "packageName": "com.example.app",
              "className": "com.example.app.Foo",
              "member": "bar",
              "type": "method",
              "argTypes": "int, 123bad",
              "value": "ok",
              "enabled": true
            }]
        """.trimIndent()
        assertFalse(CustomHookValidator.validate(badArg).isValid)

        val dup = """
            [
              {"packageName": "com.example.app", "className": "a.b.C", "member": "m", "type": "field", "value": "1", "enabled": true},
              {"packageName": "com.example.app", "className": "a.b.C", "member": "m", "type": "field", "value": "2", "enabled": true}
            ]
        """.trimIndent()
        val detailed = CustomHookValidator.validateDetailed(dup)
        assertFalse(detailed.isValid)
        assertTrue(detailed.issues.any { it.message.contains("duplicates", ignoreCase = true) })
    }
}
