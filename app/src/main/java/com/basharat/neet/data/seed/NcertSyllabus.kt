package com.basharat.neet.data.seed

import com.basharat.neet.data.Subject
import com.basharat.neet.data.Subject.BOTANY
import com.basharat.neet.data.Subject.INORGANIC
import com.basharat.neet.data.Subject.ORGANIC
import com.basharat.neet.data.Subject.PHYSICAL
import com.basharat.neet.data.Subject.PHYSICS
import com.basharat.neet.data.Subject.ZOOLOGY
import com.basharat.neet.data.db.ChapterEntity

/**
 * NCERT rationalised syllabus (Reprint 2026-27), 79 chapters.
 * Physics 28 (14 + 14), Physical 8, Inorganic 4, Organic 7, Zoology 15 (9 + 6), Botany 17 (10 + 7).
 * The Botany/Zoology split is the common coaching convention, not an official NTA list.
 *
 * Ids are stable forever: "phy11_04", "che12_10", "bio11_09". Biology ids keep the NCERT book number,
 * so a chapter can move between Botany and Zoology without a new id.
 * Never change or reuse an id; add a Room migration if the syllabus changes.
 */
object NcertSyllabus {

    private val physics11 = listOf(
        "Units and Measurements", "Motion in a Straight Line", "Motion in a Plane", "Laws of Motion",
        "Work, Energy and Power", "System of Particles and Rotational Motion", "Gravitation",
        "Mechanical Properties of Solids", "Mechanical Properties of Fluids", "Thermal Properties of Matter",
        "Thermodynamics", "Kinetic Theory", "Oscillations", "Waves",
    )
    private val physics12 = listOf(
        "Electric Charges and Fields", "Electrostatic Potential and Capacitance", "Current Electricity",
        "Moving Charges and Magnetism", "Magnetism and Matter", "Electromagnetic Induction", "Alternating Current",
        "Electromagnetic Waves", "Ray Optics and Optical Instruments", "Wave Optics",
        "Dual Nature of Radiation and Matter", "Atoms", "Nuclei",
        "Semiconductor Electronics: Materials, Devices and Simple Circuits",
    )
    // v0.27.0: no Chemistry subject. The old Chemistry book is split permanently, like Biology.
    private val chemistry11 = listOf(
        "Some Basic Concepts of Chemistry" to PHYSICAL,
        "Structure of Atom" to PHYSICAL,
        "Classification of Elements and Periodicity in Properties" to INORGANIC,
        "Chemical Bonding and Molecular Structure" to INORGANIC,
        "Thermodynamics" to PHYSICAL,
        "Equilibrium" to PHYSICAL,
        "Redox Reactions" to PHYSICAL,
        "Organic Chemistry: Some Basic Principles and Techniques" to ORGANIC,
        "Hydrocarbons" to ORGANIC,
    )
    private val chemistry12 = listOf(
        "Solutions" to PHYSICAL,
        "Electrochemistry" to PHYSICAL,
        "Chemical Kinetics" to PHYSICAL,
        "The d- and f-Block Elements" to INORGANIC,
        "Coordination Compounds" to INORGANIC,
        "Haloalkanes and Haloarenes" to ORGANIC,
        "Alcohols, Phenols and Ethers" to ORGANIC,
        "Aldehydes, Ketones and Carboxylic Acids" to ORGANIC,
        "Amines" to ORGANIC,
        "Biomolecules" to ORGANIC,
    )
    private val biology11 = listOf(
        "The Living World" to BOTANY,
        "Biological Classification" to BOTANY,
        "Plant Kingdom" to BOTANY,
        "Animal Kingdom" to ZOOLOGY,
        "Morphology of Flowering Plants" to BOTANY,
        "Anatomy of Flowering Plants" to BOTANY,
        "Structural Organisation in Animals" to ZOOLOGY,
        "Cell: The Unit of Life" to BOTANY,
        "Biomolecules" to ZOOLOGY,
        "Cell Cycle and Cell Division" to BOTANY,
        "Photosynthesis in Higher Plants" to BOTANY,
        "Respiration in Plants" to BOTANY,
        "Plant Growth and Development" to BOTANY,
        "Breathing and Exchange of Gases" to ZOOLOGY,
        "Body Fluids and Circulation" to ZOOLOGY,
        "Excretory Products and their Elimination" to ZOOLOGY,
        "Locomotion and Movement" to ZOOLOGY,
        "Neural Control and Coordination" to ZOOLOGY,
        "Chemical Coordination and Integration" to ZOOLOGY,
    )
    private val biology12 = listOf(
        "Sexual Reproduction in Flowering Plants" to BOTANY,
        "Human Reproduction" to ZOOLOGY,
        "Reproductive Health" to ZOOLOGY,
        "Principles of Inheritance and Variation" to BOTANY,
        "Molecular Basis of Inheritance" to BOTANY,
        "Evolution" to ZOOLOGY,
        "Human Health and Disease" to ZOOLOGY,
        "Microbes in Human Welfare" to BOTANY,
        "Biotechnology: Principles and Processes" to ZOOLOGY,
        "Biotechnology and its Applications" to ZOOLOGY,
        "Organisms and Populations" to BOTANY,
        "Ecosystem" to BOTANY,
        "Biodiversity and Conservation" to BOTANY,
    )

    private fun book(prefix: String, subject: Subject, classLevel: Int, titles: List<String>) =
        titles.mapIndexed { i, t -> chapter(prefix, subject, classLevel, i + 1, t) }

    private fun bio(classLevel: Int, titles: List<Pair<String, Subject>>) =
        titles.mapIndexed { i, (t, s) -> chapter("bio", s, classLevel, i + 1, t) }

    private fun chem(classLevel: Int, titles: List<Pair<String, Subject>>) =
        titles.mapIndexed { i, (t, s) -> chapter("che", s, classLevel, i + 1, t) }

    private fun chapter(prefix: String, subject: Subject, classLevel: Int, n: Int, title: String) = ChapterEntity(
        id = "%s%d_%02d".format(prefix, classLevel, n),
        subject = subject,
        classLevel = classLevel,
        ncertNumber = n,
        title = title,
        sortOrder = (classLevel - 11) * 100 + n,
    )

    val chapters: List<ChapterEntity> =
        book("phy", PHYSICS, 11, physics11) + book("phy", PHYSICS, 12, physics12) +
            chem(11, chemistry11) + chem(12, chemistry12) +
            bio(11, biology11) + bio(12, biology12)

    /** v0.21.0: the NCERT name of a chapter id (for "leave empty for the NCERT name" after a rename). */
    val titleById: Map<String, String> by lazy { chapters.associate { it.id to it.title } }
}
